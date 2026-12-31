/**
 * 编码闸公共库（零第三方依赖，Node ESM ≥18）—— kmp-scene-3d 参数化版
 *
 * 供 coding-gate-ask.mjs / gate-unlock.mjs / compile-verify-stamp.mjs / compile-verify-stop.mjs /
 * review-publish.mjs 共用：
 * - 工作流参数（.codebuddy/workflow.json：源码路径 / ACL / 编译命令 / skill 名 / 会话 TTL）
 * - 会话级 role（role-<sid>）与整会话解锁标记（轻量闸：放行词命中即解锁，不因新消息重新上锁）
 * - 源码快照（source_snapshot）与 git 变更判定
 * - 工作区状态文件（.codebuddy/hooks/.state/*.json）原子读写
 * - 放行词判定（BLOCK 优先 + 否定句保护）
 *
 * 与 phomemo2 副本的关系：复制后独立演进；路径 / 命令差异全部走 workflow.json，不写死在本文件。
 */
import {
  readFileSync,
  writeFileSync,
  appendFileSync,
  existsSync,
  statSync,
  mkdirSync,
  renameSync,
  readdirSync,
  realpathSync,
  rmSync
} from 'node:fs';
import { tmpdir } from 'node:os';
import { createHash } from 'node:crypto';
import { join, dirname, relative, basename, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { spawnSync } from 'node:child_process';

/** 由脚本自身位置推导项目根（不依赖环境变量，最可靠） */
export const PROJECT_ROOT = join(dirname(fileURLToPath(import.meta.url)), '..', '..');
export const OFF_FILE = join(PROJECT_ROOT, '.codebuddy', 'hooks', '.gate-off');
export const WORKFLOW_FILE = join(PROJECT_ROOT, '.codebuddy', 'workflow.json');

/**
 * 读取工作流参数；文件缺失 / JSON 损坏时回退内置默认值（hooks 永不因配置损坏而失效）。
 * 默认值 = 本仓起步口径；正式口径以 workflow.json 为准。
 */
export function loadWorkflow(file = WORKFLOW_FILE) {
  const defaults = {
    project_id: 'kmp-scene-3d',
    skills: { coding: 'kmp-scene-3d-coding', review: 'kmp-scene-3d-code-review' },
    docs: { plans_dir: 'docs/plans', reviews_dir: 'docs/reviews', changelog: 'CHANGELOG.md' },
    source: {
      extensions: ['.kt', '.kts', '.rs', '.c', '.cpp', '.h', '.toml', '.properties', '.gradle'],
      build_files: ['(^|/)build\\.gradle(\\.kts)?$', '(^|/)settings\\.gradle(\\.kts)?$', '(^|/)gradle\\.properties$']
    },
    acl: {
      coding_deny: ['^docs/reviews/'],
      review_deny: ['^docs/reviews/', '^CHANGELOG\\.md$']
    },
    compile: { default_command: ['./gradlew', 'compileDebugKotlinAndroid', 'compileKotlinJs'] },
    gate: { session_ttl_hours: 12 }
  };
  try {
    const raw = JSON.parse(readFileSync(file, 'utf8'));
    return {
      ...defaults,
      ...raw,
      skills: { ...defaults.skills, ...(raw.skills || {}) },
      docs: { ...defaults.docs, ...(raw.docs || {}) },
      source: { ...defaults.source, ...(raw.source || {}) },
      acl: { ...defaults.acl, ...(raw.acl || {}) },
      compile: { ...defaults.compile, ...(raw.compile || {}) },
      gate: { ...defaults.gate, ...(raw.gate || {}) }
    };
  } catch {
    return defaults;
  }
}

export const WORKFLOW = loadWorkflow();

/** 会话级标记（解锁 / role / 手动解锁）有效期：轻量闸 = 整会话（默认 12 小时），不再是单轮 20 分钟 */
const SESSION_TTL_MS = Math.max(1, Number(WORKFLOW.gate?.session_ttl_hours) || 12) * 60 * 60 * 1000;

export const projectDir =
  process.env.CODEBUDDY_PROJECT_DIR || process.env.CLAUDE_PROJECT_DIR || PROJECT_ROOT;
export const TAG = createHash('md5').update(projectDir).digest('hex').slice(0, 8);
export const TMP = tmpdir();
/** 旧版临时目录标记前缀（仅用于 prune 清理历史残留；新状态统一写 STATE_DIR） */
export const LEGACY_TMP_PREFIX = `codebuddy-gate-${TAG}-`;
/**
 * 解锁 / 手动解锁 / role 的有效期（毫秒）。
 * 轻量闸口径（kmp-scene-3d，2026-12-30 用户裁定）：长任务经常无人看管，放行词命中一次即整会话有效；
 * 新的 UserPromptSubmit **不再**清空解锁标记（见 coding-gate-ask.mjs）。
 */
export const UNLOCK_TTL_MS = SESSION_TTL_MS;
/**
 * 唯一状态目录（2026-12-28 起：角色 / 确认闸标记 / 编译证据 / review 发布登记全部落这里）。
 * 不再向系统临时目录分散写标记；日志、outbox 同在此目录。
 */
export const STATE_DIR = join(PROJECT_ROOT, '.codebuddy', 'hooks', '.state');
export const OUTBOX_DIR = join(STATE_DIR, 'review-outbox');
export const LOG = join(STATE_DIR, 'log');
export const UNLOCK_MANUAL = join(STATE_DIR, 'unlock');
export const SNAPSHOT_ALGO = 'v2-gitblob';

export function safeSid(sid) {
  return String(sid || '').replace(/[^A-Za-z0-9._-]/g, '_');
}

/**
 * 根会话（hook payload 使用的会话 ID）来源：
 * CodeBuddy 子 Agent 的 Bash 环境变量 `CODEBUDDY_SESSION_ID` 是子会话自己的 ID，
 * 但子 Agent 调工具时 hook payload 的 `session_id` 是父/根会话 ID（BAGGAGE `codebuddy.session_id`
 * / `CODEBUDDY_SANDBOX_BROKER_SESSION_ID`）。角色与状态必须用同一个根会话 ID，否则
 * 子 Agent `role review` 写入的 role 与 hook 读到的 role 失配（2026-12-28 实证）。
 */
export function getRootSessionId(env = process.env) {
  const baggage = String(env.BAGGAGE || '');
  const m = /(?:^|[,; ])codebuddy\.session_id=([^,; ]+)/.exec(baggage);
  if (m && m[1]) return m[1].trim();
  return String(env.CODEBUDDY_SANDBOX_BROKER_SESSION_ID || '').trim();
}

/** 会话 ID：显式参数优先，其次根会话（BAGGAGE/沙箱兄弟会话），其次环境变量；取不到返回 '' */
export function getSessionId(explicit) {
  return String(
    explicit ||
      getRootSessionId() ||
      process.env.CODEBUDDY_SESSION_ID ||
      process.env.CLAUDE_SESSION_ID ||
      ''
  ).trim();
}

/** hook 会话 ID：优先根会话（与 getSessionId 写入侧同源），缺失回退 payload / 环境变量 */
export function resolveSessionId(payloadSid, env = process.env) {
  return String(
    getRootSessionId(env) ||
      payloadSid ||
      env.CODEBUDDY_SESSION_ID ||
      env.CLAUDE_SESSION_ID ||
      ''
  ).trim();
}

export function gateOff() {
  return (process.env.CODING_GATE || '').toLowerCase() === 'off' || existsSync(OFF_FILE);
}

export function appendLog(msg) {
  try {
    mkdirSync(STATE_DIR, { recursive: true });
    appendFileSync(LOG, `${new Date().toISOString()} ${msg}\n`);
  } catch {
    /* 日志失败绝不影响主流程 */
  }
}

export function isFreshFile(file) {
  try {
    return Date.now() - statSync(file).mtimeMs < UNLOCK_TTL_MS;
  } catch {
    return false;
  }
}

/** 按会话的 role 标记路径（取不到 sid 返回 ''）；状态统一在 STATE_DIR */
export function rolePath(sid) {
  const s = safeSid(sid);
  return s ? join(STATE_DIR, `role-${s}`) : '';
}

export const stateFile = (name) => join(STATE_DIR, name);
export const unlockPath = (sid) => stateFile(`unlock-${safeSid(sid) || 'default'}`);
export const approvedPath = (sid) => stateFile(`approved-${safeSid(sid) || 'default'}.json`);
export const denyPath = (sid) => stateFile(`deny-${safeSid(sid) || 'default'}.json`);
export const tamperPath = (sid) => stateFile(`tamper-${safeSid(sid) || 'default'}.json`);
export const modePath = (sid) => stateFile(`mode-${safeSid(sid) || 'default'}.json`);
export const verifyDenyPath = (sid) => stateFile(`verify-deny-${safeSid(sid) || 'default'}`);
/** 轻量闸：本会话是否已提示过「先写 Plan」（只提示一次，避免每次写文件都刷屏） */
export const remindedPath = (sid) => stateFile(`reminded-${safeSid(sid) || 'default'}`);

export function writeStateText(file, text) {
  mkdirSync(dirname(file), { recursive: true });
  writeFileSync(file, text);
}

/**
 * 新一轮用户消息到达时的清理（轻量闸）：只清已批准文件 / 拦截计数 / tamper 标记。
 * **不清**会话解锁与手动解锁——放行词命中一次即整会话有效（直到 TTL 过期或用户执行 gate-unlock off）。
 * 返回清理条数。
 */
export function resetTurnState(sid) {
  let cleared = 0;
  for (const file of [approvedPath(sid), denyPath(sid), tamperPath(sid)]) {
    try {
      if (existsSync(file)) {
        rmSync(file);
        cleared += 1;
      }
    } catch {
      /* 清理失败不阻塞主流程，下一轮仍会被覆盖 */
    }
  }
  return cleared;
}

export function touchSessionUnlock(sid) {
  try {
    writeStateText(unlockPath(sid), String(Date.now()));
    return true;
  } catch {
    return false;
  }
}

export function isSessionUnlocked(sid) {
  return isFreshFile(unlockPath(sid));
}

export function isManualUnlocked() {
  return isFreshFile(UNLOCK_MANUAL);
}

/** 是否已解锁：会话级或手动解锁，任一有效即放行 */
export function isUnlocked(sid) {
  return isSessionUnlocked(sid) || isManualUnlocked();
}

export function touchManualUnlock() {
  mkdirSync(STATE_DIR, { recursive: true });
  writeFileSync(UNLOCK_MANUAL, String(Date.now()));
  return true;
}

export function setRole(sid, role) {
  const file = rolePath(sid);
  if (!file) return false;
  writeStateText(file, role);
  return true;
}

export function clearRole(sid) {
  const file = rolePath(sid);
  if (!file) return false;
  if (!existsSync(file)) return false;
  try {
    rmSync(file);
    return true;
  } catch {
    return false;
  }
}

export function isRoleExpired(sid) {
  const file = rolePath(sid);
  if (!file) return false;
  try {
    return existsSync(file) && !isFreshFile(file);
  } catch {
    return false;
  }
}

/**
 * 读取指定会话的有效角色（role-<sid>，有效期 = UNLOCK_TTL_MS，活跃会话滑动续期）
 * @param {string} sid hook payload 解析后的会话 ID
 * @param {{touch?: boolean}} [opts] touch=true 时刷新 mtime 实现滑动续期
 * @returns {'coding'|'review'|''}
 */
export function readActiveRole(sid, opts = {}) {
  if (!sid) return '';
  const file = rolePath(sid);
  if (!file) return '';
  try {
    if (!existsSync(file)) return '';
    const r = readFileSync(file, 'utf8').trim().toLowerCase();
    if (r !== 'coding' && r !== 'review') return '';
    if (!isFreshFile(file)) return '';
    if (opts.touch) {
      try {
        writeFileSync(file, r);
      } catch {
        /* 续期失败不影响本次判定 */
      }
    }
    return r;
  } catch {
    return '';
  }
}

/** 读取已批准文件列表（兼容旧结构 {ts, paths}） */
export function readApprovedList(sid) {
  const file = approvedPath(sid);
  try {
    if (!existsSync(file)) return [];
    const arr = JSON.parse(readFileSync(file, 'utf8')).paths || [];
    return Array.isArray(arr) ? arr : [];
  } catch {
    return [];
  }
}

export function rememberApproved(sid, target) {
  try {
    const list = readApprovedList(sid);
    if (target && !list.includes(target)) {
      list.push(target);
      writeJsonAtomic(approvedPath(sid), { ts: Date.now(), paths: list });
      return true;
    }
  } catch {
    /* 记不住就退回每次都拦，不影响安全 */
  }
  return false;
}

export function isApproved(sid, target) {
  return !!target && readApprovedList(sid).includes(target);
}

/** 同一受保护文件被拦次数 +1；读写失败返回 fallback（保险丝放行，避免死锁） */
export function bumpFileDeny(sid, target, fallback = 6) {
  try {
    const file = denyPath(sid);
    let map = {};
    if (existsSync(file)) map = JSON.parse(readFileSync(file, 'utf8')).map || {};
    const n = (map[target] || 0) + 1;
    map[target] = n;
    writeJsonAtomic(file, { ts: Date.now(), map });
    return n;
  } catch {
    return fallback;
  }
}

export function setTamper(sid, info) {
  try {
    writeJsonAtomic(tamperPath(sid), { ts: Date.now(), ...(info || {}) });
  } catch {
    /* 记录失败仍拦截本次 shell */
  }
}

export function hasTamper(sid) {
  return existsSync(tamperPath(sid));
}

export function setMode(sid, mode) {
  try {
    writeJsonAtomic(modePath(sid), { mode, ts: Date.now() });
  } catch {
    /* 模式记录失败不阻塞放行；Stop 门禁按无模式处理 */
  }
}

export function getMode(sid) {
  try {
    const obj = JSON.parse(readFileSync(modePath(sid), 'utf8'));
    return obj && typeof obj.mode === 'string' ? obj.mode : '';
  } catch {
    return '';
  }
}

export function bumpVerifyDeny(sid, fallback = 3) {
  try {
    const file = verifyDenyPath(sid);
    let n = 0;
    if (existsSync(file)) {
      n = Number(JSON.parse(readFileSync(file, 'utf8')).n || 0);
    }
    n += 1;
    writeStateText(file, JSON.stringify({ ts: Date.now(), n }));
    return n;
  } catch {
    return fallback;
  }
}

export function clearVerifyDeny(sid) {
  try {
    writeStateText(verifyDenyPath(sid), JSON.stringify({ ts: Date.now(), n: 0 }));
  } catch {
    /* ignore */
  }
}

/** off 命令：清理所有会话的放行/计数/角色标记（保留 baseline/verify 证据与日志） */
export function clearAllGuardMarkers() {
  let n = 0;
  try {
    for (const f of readdirSync(STATE_DIR)) {
      if (
        /^(role-.+|unlock-.+|unlock|approved-.+\.json|deny-.+\.json|tamper-.+\.json|mode-.+\.json|verify-deny-.+|reminded-.+|await-confirm-.+\.json)$/.test(
          f
        )
      ) {
        try {
          rmSync(join(STATE_DIR, f));
          n += 1;
        } catch {
          /* ignore */
        }
      }
    }
  } catch {
    /* state 目录不存在则跳过 */
  }
  return n;
}

/** 归一化为项目相对路径：先解析软链（macOS /tmp → /private/tmp 等），再剥离项目根与 ../ */
export function toProjectRel(p) {
  const canonical = (x) => {
    try {
      return realpathSync(x);
    } catch {
      try {
        return join(realpathSync(dirname(x)), basename(x));
      } catch {
        return resolve(x);
      }
    }
  };
  const target = canonical(String(p)).replace(/\\/g, '/');
  const root = canonical(PROJECT_ROOT).replace(/\\/g, '/');
  let s = target;
  if (s === root) return '';
  if (s.startsWith(`${root}/`)) s = s.slice(root.length + 1);
  s = s.replace(/^\.\//, '');
  const parts = [];
  for (const seg of s.split('/')) {
    if (!seg || seg === '.') continue;
    if (seg === '..') parts.pop();
    else parts.push(seg);
  }
  return parts.join('/');
}

export function statePath(name) {
  return join(STATE_DIR, name);
}

export function readStateJson(file) {
  try {
    if (!file || !existsSync(file)) return null;
    return JSON.parse(readFileSync(file, 'utf8'));
  } catch {
    return null;
  }
}

export function writeJsonAtomic(file, obj) {
  mkdirSync(dirname(file), { recursive: true });
  const tmp = `${file}.tmp-${process.pid}`;
  writeFileSync(tmp, JSON.stringify(obj, null, 2));
  renameSync(tmp, file);
}

/** 编译基线 / 证据戳（仍按会话分文件，统一在 STATE_DIR 内；统一走本模块读写） */
export function readBaseline(sid) {
  return readStateJson(statePath(`baseline-${safeSid(sid)}.json`));
}

export function writeBaseline(sid, baseline) {
  writeJsonAtomic(statePath(`baseline-${safeSid(sid)}.json`), baseline);
}

export function readStamp(sid) {
  return readStateJson(statePath(`verify-${safeSid(sid)}.json`));
}

export function writeStamp(sid, stamp) {
  writeJsonAtomic(statePath(`verify-${safeSid(sid)}.json`), stamp);
}

/** 用户原话命中即解锁（放行词）。裸「2」「3」不解锁：2=先出计划、3=grill 定清后再出计划 */
export const UNLOCK_PROMPT_RE =
  /(^\s*1(?=\s|[，,。.!！；;:：、）)]|$)|(?:^|[；;，,])\s*1\s*[.。!！]*\s*$|直接改|直接开始|跳过确认|不用问|开始执行|按计划执行|按计划行事|执行计划|照做|就这么改|可以改|接受计划|批准计划|同意计划|立即开始|开始吧|开始编码|最小改动|速速改|速速开工|继续)/;

/** 用户原话命中即**不**解锁（先计划 / grill / 叫停） */
export const BLOCK_PROMPT_RE =
  /(^\s*[23]\s*$|先制定执行计划|先出计划|先看计划|先出方案|再\s*grill|grill一下|审讯一下|完全确定|不要改|别改|先别|暂停)/;

/** 否定词（“不用问”本身是放行词，不视为否定前缀） */
const NEGATION_RE = /(不要|别|先别|暂不|不必|不能|禁止|拒绝|勿|不(?!用问))/;

/** 引号内的引用文本不视为放行词（如「为什么拦截“按计划行事”？」） */
const QUOTED_SPAN_RE = /["“”‘’「」『』`][^"“”‘’「」『』`]*["“”‘’「」『』`]/g;

/**
 * 放行词判定：BLOCK 优先；对每个 UNLOCK 命中，检查命中点前 20 字符内是否含否定词。
 * 引号内引用先剥离（避免提问里引用放行词误触发）。
 * 宁可少解锁（用户重发 1 即可），不可把“不要直接改…”误解锁。
 */
export function isUnlockPrompt(prompt) {
  const p = String(prompt || '').replace(QUOTED_SPAN_RE, ' ');
  if (BLOCK_PROMPT_RE.test(p)) return false;
  const re = new RegExp(UNLOCK_PROMPT_RE.source, 'g');
  let m;
  while ((m = re.exec(p)) !== null) {
    const before = p.slice(Math.max(0, m.index - 20), m.index);
    if (!NEGATION_RE.test(before)) return true;
    if (m[0].length === 0) re.lastIndex += 1;
  }
  return false;
}

// ── 源码快照（源码 / 资源 / 构建配置；扩展名与构建文件正则来自 workflow.json）──────
const SOURCE_EXT = new Set((WORKFLOW.source?.extensions || []).map((e) => String(e).toLowerCase()));
const BUILD_FILE_RES = (WORKFLOW.source?.build_files || []).map((re) => new RegExp(re));
const SKIP_DIR_NAMES = new Set(['.git', '.gradle', '.idea', 'build', 'node_modules', 'target', '.kotlin']);

/** 该相对路径是否属于“源码/资源/构建配置”（改这些应触发编译证据） */
export function isSourcePath(rel) {
  const p = String(rel || '').replace(/\\/g, '/').replace(/^\.\//, '');
  if (!p || p.startsWith('../')) return false;
  if (p.split('/').some((seg) => SKIP_DIR_NAMES.has(seg))) return false;
  if (p.startsWith('.codebuddy/') || p.startsWith('docs/')) return false;
  const base = p.slice(p.lastIndexOf('/') + 1);
  const dot = base.lastIndexOf('.');
  const ext = dot > 0 ? base.slice(dot).toLowerCase() : '';
  if (BUILD_FILE_RES.some((re) => re.test(p))) return true;
  if (/(^|\/)src\//.test(p) && SOURCE_EXT.has(ext)) return true;
  return false;
}

function git(cwd, args) {
  const r = spawnSync('git', args, {
    cwd,
    encoding: 'utf8',
    maxBuffer: 64 * 1024 * 1024
  });
  if (r.error || r.status !== 0) return null;
  return r.stdout || '';
}

function walkSourceFiles(root, dir, out) {
  let entries = [];
  try {
    entries = readdirSync(dir, { withFileTypes: true });
  } catch {
    return;
  }
  for (const e of entries) {
    const full = join(dir, e.name);
    const rel = relative(root, full).replace(/\\/g, '/');
    if (e.isDirectory()) {
      if (SKIP_DIR_NAMES.has(e.name)) continue;
      if (rel === '.codebuddy' || rel === 'docs' || rel === '.git') continue;
      walkSourceFiles(root, full, out);
    } else if (e.isFile()) {
      if (isSourcePath(rel)) out.push(rel);
    }
  }
}

/** 列出参与快照的文件（git 可用时用 git ls-files，非 git 目录回退遍历） */
export function listSourceFiles(root = PROJECT_ROOT) {
  const out = git(root, ['ls-files', '-co', '--exclude-standard', '-z']);
  if (out != null) {
    return [...new Set(out.split('\0').filter(Boolean))].filter(isSourcePath).sort();
  }
  const arr = [];
  walkSourceFiles(root, root, arr);
  return arr.sort();
}

function splitZ(out) {
  return out.split('\0').filter(Boolean);
}

/** git blob 对象 SHA-1（与 git 索引里的 OID 同算法，含未跟踪/脏文件也一致） */
function gitBlobSha1(buf) {
  return createHash('sha1').update(`blob ${buf.length}\0`).update(buf).digest('hex');
}

function aggregateSnapshot(entries) {
  const rows = [...entries.keys()].sort().map((rel) => `${rel}\0${entries.get(rel)}`);
  return createHash('sha256').update(`snapshot-v2-gitblob\0${rows.join('\n')}`).digest('hex');
}

/**
 * git 快速路径：干净已跟踪源文件用 index 里的 blob OID，不读内容；
 * 只读脏/未跟踪源文件算 git blob sha1；已删除文件从快照移除。
 * 失败（非 git 仓库/git 不可用）返回 null，由调用方走遍历回退。
 */
function gitSourceEntries(root) {
  const ls = git(root, ['ls-files', '-s', '-z']);
  const unstaged = git(root, ['diff', '--name-only', '-z']);
  const staged = git(root, ['diff', '--cached', '--name-only', '-z']);
  const untracked = git(root, ['ls-files', '-o', '--exclude-standard', '-z']);
  const deleted = git(root, ['ls-files', '--deleted', '-z']);
  if (ls == null || unstaged == null || staged == null || untracked == null || deleted == null) {
    return null;
  }
  const deletedSet = new Set(splitZ(deleted));
  const dirty = new Set([...splitZ(unstaged), ...splitZ(staged), ...deletedSet]);
  const entries = new Map();
  for (const rec of splitZ(ls)) {
    const tab = rec.indexOf('\t');
    if (tab < 0) continue;
    const meta = rec.slice(0, tab).split(' ');
    const oid = meta[1];
    const stage = meta[2];
    if (stage !== '0') continue;
    const rel = rec.slice(tab + 1);
    if (!isSourcePath(rel) || dirty.has(rel)) continue;
    entries.set(rel, oid);
  }
  const applyWorktree = (rel) => {
    if (!isSourcePath(rel)) return;
    if (deletedSet.has(rel)) {
      entries.delete(rel);
      return;
    }
    try {
      entries.set(rel, gitBlobSha1(readFileSync(join(root, rel))));
    } catch {
      entries.delete(rel);
    }
  };
  for (const rel of dirty) applyWorktree(rel);
  for (const rel of splitZ(untracked)) applyWorktree(rel);
  return entries;
}

/**
 * 工作区源码快照（算法 v2-gitblob）：
 * 源码/资源/构建配置的「相对路径 + 内容 git blob sha1」排序聚合。
 * 只随文件内容变化，不随 git commit 变化；git 不可用时走遍历回退但同算法。
 */
export function computeSourceSnapshot(root = PROJECT_ROOT) {
  const gitEntries = gitSourceEntries(root);
  if (gitEntries) return aggregateSnapshot(gitEntries);
  const files = [];
  walkSourceFiles(root, root, files);
  const entries = new Map();
  for (const rel of [...new Set(files)].sort()) {
    try {
      entries.set(rel, gitBlobSha1(readFileSync(join(root, rel))));
    } catch {
      /* 文件在遍历中消失则跳过 */
    }
  }
  return aggregateSnapshot(entries);
}

/** git 工作区是否存在受保护源码/构建文件改动（baseline 缺失时的 skip 兜底） */
export function hasProtectedGitChanges(root = PROJECT_ROOT) {
  const out = git(root, ['status', '--porcelain', '--untracked-files=all']);
  if (out == null) return false;
  for (const line of out.split('\n')) {
    if (!line.trim()) continue;
    let p = line.slice(3).trim();
    if (p.startsWith('"') && p.endsWith('"')) p = p.slice(1, -1);
    const candidates = p.includes(' -> ') ? p.split(' -> ') : [p];
    if (candidates.some((c) => isSourcePath(c))) return true;
  }
  return false;
}

export const TMP_RETENTION_MS = 24 * 60 * 60 * 1000;
export const STATE_RETENTION_MS = 30 * 24 * 60 * 60 * 1000;

function olderThan(file, cutoff) {
  try {
    return statSync(file).mtimeMs < cutoff;
  } catch {
    return false;
  }
}

/**
 * 清理过期状态（全部在 STATE_DIR，另兼容清理旧系统临时目录残留）：
 * - STATE_DIR 会话标记（role/unlock/approved/deny/tamper/mode/verify-deny）按 tmpRetentionMs；
 *   baseline/verify 证据按 stateRetentionMs；outbox 按 tmpRetentionMs；永不清理 gate log 与当前 sid 状态
 * - 旧版 TMP（codebuddy-gate-<tag>-*）残留按 tmpRetentionMs 清理
 */
export function pruneStale({
  sid = '',
  tmpRetentionMs = TMP_RETENTION_MS,
  stateRetentionMs = STATE_RETENTION_MS
} = {}) {
  const cur = safeSid(sid);
  const now = Date.now();
  const tmpCutoff = now - tmpRetentionMs;
  const stateCutoff = now - stateRetentionMs;
  let tmpRemoved = 0;
  let stateRemoved = 0;
  let legacyRemoved = 0;
  const curFiles = cur
    ? new Set([
        `role-${cur}`,
        `unlock-${cur}`,
        `approved-${cur}.json`,
        `deny-${cur}.json`,
        `tamper-${cur}.json`,
        `mode-${cur}.json`,
        `verify-deny-${cur}`,
        `reminded-${cur}`,
        `baseline-${cur}.json`,
        `verify-${cur}.json`,
        `verify-${cur}.log`
      ])
    : new Set();

  // 旧版 TMP 残留（已迁到 STATE_DIR）
  try {
    for (const f of readdirSync(TMP)) {
      if (!f.startsWith(LEGACY_TMP_PREFIX)) continue;
      const suffix = f.slice(LEGACY_TMP_PREFIX.length);
      if (suffix === 'log') continue;
      const full = join(TMP, f);
      if (suffix === 'role' || suffix === 'latest.json') {
        try {
          rmSync(full);
          legacyRemoved += 1;
        } catch {
          /* ignore */
        }
        continue;
      }
      if (olderThan(full, tmpCutoff)) {
        try {
          rmSync(full);
          legacyRemoved += 1;
        } catch {
          /* ignore */
        }
      }
    }
  } catch {
    /* TMP 不可读则跳过 */
  }

  // 统一状态目录
  try {
    for (const f of readdirSync(STATE_DIR)) {
      const full = join(STATE_DIR, f);
      if (f === 'log' || f === 'review-outbox') continue;
      if (curFiles.has(f)) continue;
      if (f === 'latest.json' || f === 'role') {
        try {
          rmSync(full);
          legacyRemoved += 1;
        } catch {
          /* ignore */
        }
        continue;
      }
      if (/^baseline-.+\.json$/.test(f) || /^verify-.+\.(json|log)$/.test(f) || /\.tmp-\d+$/.test(f)) {
        if (olderThan(full, stateCutoff)) {
          try {
            rmSync(full);
            stateRemoved += 1;
          } catch {
            /* ignore */
          }
        }
        continue;
      }
      if (
        /^(role-.+|unlock-.+|unlock|approved-.+\.json|deny-.+\.json|tamper-.+\.json|mode-.+\.json|verify-deny-.+|reminded-.+|verify-[^.]+)$/.test(
          f
        ) &&
        olderThan(full, tmpCutoff)
      ) {
        try {
          rmSync(full);
          tmpRemoved += 1;
        } catch {
          /* ignore */
        }
      }
    }
  } catch {
    /* state 目录不存在则跳过 */
  }

  // review outbox（子 Agent 受控输出暂存）
  try {
    for (const f of readdirSync(OUTBOX_DIR)) {
      const full = join(OUTBOX_DIR, f);
      if (olderThan(full, tmpCutoff)) {
        try {
          rmSync(full);
          tmpRemoved += 1;
        } catch {
          /* ignore */
        }
      }
    }
  } catch {
    /* outbox 不存在则跳过 */
  }

  return { tmpRemoved, stateRemoved, legacyRemoved };
}
