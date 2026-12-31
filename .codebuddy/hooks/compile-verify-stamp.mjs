#!/usr/bin/env node
/**
 * 编译完成门 · 证据状态 v2（run / skip / check）
 *
 * 用法（推荐经 sh .codebuddy/hooks/run-hook.sh 调用，避免 PATH 缺 node）：
 *   compile-verify-stamp.mjs run --reason "..." [--session SID] -- <命令及参数>
 *   compile-verify-stamp.mjs skip --reason "..." [--session SID]
 *   compile-verify-stamp.mjs check --session SID
 *
 * 设计：
 * - run：脚本自己执行命令（真实 exit_code）、落日志（log_sha256）、绑定执行前源码快照 source_snapshot；
 *   不再接受 AI 自报 --exit。执行后若源码快照变化则证据无效。
 * - skip：仅当相对本会话 baseline 无源码/构建改动（baseline 缺失/过期时用 git status 兜底）才允许写 need_compile=false。
 * - check：重算当前工作区快照并校验戳/日志，供编码自查与审核员复核；exit 0 PASS / 2 FAIL。
 *   已移除 --latest 与全局 latest.json（多会话会互相覆盖），必须显式给 --session。
 * - 旧 record --need/--exit 自证接口已删除；遇到直接报用法错误。
 *
 * 状态文件在 .codebuddy/hooks/.state/（gitignored）：
 *   baseline-<sid>.json  verify-<sid>.json  verify-<sid>.log
 *
 * kmp-scene-3d：源码 / 构建文件判定走 lib-gate.mjs isSourcePath（扩展名与构建文件正则来自 .codebuddy/workflow.json）；
 * 默认全 target 编译命令见 workflow.json 的 compile.default_command。
 */
import { existsSync, readFileSync, writeFileSync, mkdirSync, realpathSync } from 'node:fs';
import { createHash } from 'node:crypto';
import { spawnSync } from 'node:child_process';
import { dirname } from 'node:path';
import { fileURLToPath } from 'node:url';
import {
  PROJECT_ROOT,
  gateOff,
  appendLog,
  getSessionId,
  safeSid,
  statePath,
  computeSourceSnapshot,
  hasProtectedGitChanges,
  readActiveRole,
  isRoleExpired,
  readBaseline,
  writeBaseline,
  readStamp,
  writeStamp,
  SNAPSHOT_ALGO
} from './lib-gate.mjs';

const STAMP_VERSION = 2;
const LOG_TAIL_MAX = 2000;

function sha256(text) {
  return createHash('sha256').update(text).digest('hex');
}

export function logPathFor(sid) {
  return statePath(`verify-${safeSid(sid)}.log`);
}

/** baseline 是否属于当前快照算法（旧无 algo baseline 视为缺失，回退 git 检查） */
function usableBaseline(baseline) {
  return (
    baseline &&
    baseline.algo === SNAPSHOT_ALGO &&
    typeof baseline.source_snapshot === 'string' &&
    baseline.source_snapshot
  );
}

/**
 * 校验戳与当前工作区快照/日志是否一致（check 与 Stop 共用）
 * @returns {{ok: boolean, reason: string}}
 */
export function verifyStamp(stamp, currentSnapshot) {
  if (!stamp || typeof stamp !== 'object') {
    return { ok: false, reason: '缺编译证据戳（请使用 run 执行编译，或仅文档改动使用 skip）' };
  }
  if (stamp.version !== STAMP_VERSION) {
    return { ok: false, reason: `证据戳版本不支持（${String(stamp.version)}）；旧式自证戳不再认可` };
  }
  if (typeof stamp.source_snapshot !== 'string' || !stamp.source_snapshot) {
    return { ok: false, reason: '证据戳缺 source_snapshot' };
  }
  if (stamp.snapshot_algo !== SNAPSHOT_ALGO) {
    return {
      ok: false,
      reason: `证据戳快照算法过旧或缺失（${String(stamp.snapshot_algo || '空')}）；请重新执行 run 或 skip`
    };
  }
  if (currentSnapshot && stamp.source_snapshot !== currentSnapshot) {
    return { ok: false, reason: '快照不一致：编译后源码/构建配置又有改动，请重新编译并写戳' };
  }
  if (stamp.need_compile === false) {
    if (stamp.executor !== 'skip-v2') {
      return { ok: false, reason: `skip 证据 executor 非法（${String(stamp.executor || '空')}）` };
    }
    return { ok: true, reason: stamp.reason || 'need_compile=false (skip-v2)' };
  }
  if (stamp.need_compile !== true) {
    return { ok: false, reason: '戳字段 need_compile 非法（须 true|false）' };
  }
  if (stamp.executor !== 'run-v2') {
    return { ok: false, reason: '旧式自证戳不被认可：请用 run 子命令执行编译并记录日志' };
  }
  const cmd = typeof stamp.command === 'string' ? stamp.command.trim() : '';
  if (!cmd) {
    return { ok: false, reason: 'need_compile=true 但缺 command' };
  }
  if (stamp.exit_code !== 0) {
    return { ok: false, reason: `编译未通过：exit_code=${stamp.exit_code}（command=${cmd}）` };
  }
  if (stamp.snapshot_stable === false) {
    return { ok: false, reason: '编译执行期间源码快照发生变化，证据无效' };
  }
  if (typeof stamp.log_path !== 'string' || !stamp.log_path || !existsSync(stamp.log_path)) {
    return { ok: false, reason: '缺编译日志文件（log_path 不存在）' };
  }
  let actualHash = '';
  try {
    actualHash = sha256(readFileSync(stamp.log_path));
  } catch {
    return { ok: false, reason: '编译日志不可读' };
  }
  if (!stamp.log_sha256 || actualHash !== stamp.log_sha256) {
    return { ok: false, reason: '编译日志哈希不一致（日志被改动或损坏）' };
  }
  return { ok: true, reason: 'PASS' };
}

/**
 * Stop hook 判定：仅 role-<sid>=coding 且相对 baseline 有源码改动时要求有效 PASS 戳。
 * baseline 缺失或算法过旧 → 回退 git 脏检查（不误拒，也不误放）。
 * @returns {{ ok: boolean, reason: string, stamp: object|null, role: string }}
 */
export function evaluateVerify(sessionId) {
  if (gateOff()) {
    return { ok: true, reason: 'gate off', stamp: null, role: '' };
  }
  const sid = String(sessionId || '').trim();
  if (!sid) {
    return { ok: true, reason: 'no session id', stamp: null, role: '' };
  }
  if (isRoleExpired(sid)) {
    appendLog(`VERIFY-ROLE-EXPIRED sid=${sid}`);
  }
  const role = readActiveRole(sid, { touch: false });
  if (role !== 'coding') {
    return {
      ok: true,
      reason: role ? `role not coding (${role})` : 'role not coding',
      stamp: null,
      role
    };
  }
  const current = computeSourceSnapshot(PROJECT_ROOT);
  const baseline = readBaseline(sid);
  const baselineOk = usableBaseline(baseline);
  const codeChanged = baselineOk
    ? current !== baseline.source_snapshot
    : hasProtectedGitChanges(PROJECT_ROOT);
  if (!codeChanged) {
    return {
      ok: true,
      reason: baselineOk ? 'no protected source change since baseline' : 'no protected git source change',
      stamp: null,
      role
    };
  }
  const stamp = readStamp(sid);
  const v = verifyStamp(stamp, current);
  if (!v.ok) {
    return { ok: false, reason: v.reason, stamp, role };
  }
  return { ok: true, reason: v.reason, stamp, role };
}

function parseArgs(argv) {
  const out = { _: [], flags: {}, rest: null };
  for (let i = 0; i < argv.length; i++) {
    const a = argv[i];
    if (a === '--') {
      out.rest = argv.slice(i + 1);
      break;
    }
    if (a.startsWith('--')) {
      const key = a.slice(2);
      const val = argv[i + 1] && !argv[i + 1].startsWith('--') ? argv[++i] : 'true';
      out.flags[key] = val;
      continue;
    }
    out._.push(a);
  }
  return out;
}

function requireSession(args) {
  const sid = getSessionId(args.flags.session);
  if (!sid) {
    throw new Error(
      '无法识别当前会话（缺 CODEBUDDY_SESSION_ID / CLAUDE_SESSION_ID；可传 --session SID）'
    );
  }
  return sid;
}

function cmdRun(args) {
  const sid = requireSession(args);
  const reason = String(args.flags.reason || '').trim() || 'run';
  const cmdArgs = args.rest || [];
  if (!cmdArgs.length) {
    throw new Error(
      'run 用法：compile-verify-stamp.mjs run --reason "..." [--session SID] -- <命令及参数>'
    );
  }
  const displayCmd = cmdArgs
    .map((x) => (/[\s"']/.test(x) ? JSON.stringify(x) : x))
    .join(' ');
  const before = computeSourceSnapshot(PROJECT_ROOT);
  const started = Date.now();
  const res = spawnSync(cmdArgs[0], cmdArgs.slice(1), {
    cwd: PROJECT_ROOT,
    encoding: 'utf8',
    maxBuffer: 128 * 1024 * 1024,
    shell: false
  });
  const duration = Date.now() - started;
  let output = '';
  if (res.error) output += `[spawn error] ${res.error.message}\n`;
  if (res.stdout) output += res.stdout;
  if (res.stderr) output += res.stderr;
  const logText = `$ ${displayCmd}\n${output}`;
  const logPath = logPathFor(sid);
  mkdirSync(dirname(logPath), { recursive: true });
  writeFileSync(logPath, logText);
  const exitCode = res.error ? 127 : typeof res.status === 'number' ? res.status : 1;
  const after = computeSourceSnapshot(PROJECT_ROOT);
  const snapshotStable = before === after;
  const logHash = sha256(logText);
  const stamp = {
    version: STAMP_VERSION,
    session_id: sid,
    ts: Date.now(),
    need_compile: true,
    reason,
    command: displayCmd,
    exit_code: exitCode,
    duration_ms: duration,
    source_snapshot: before,
    snapshot_algo: SNAPSHOT_ALGO,
    snapshot_stable: snapshotStable,
    log_path: logPath,
    log_sha256: logHash,
    log_tail: logText.slice(-LOG_TAIL_MAX),
    executor: 'run-v2'
  };
  writeStamp(sid, stamp);
  appendLog(
    `VERIFY-RECORD sid=${sid} mode=run need=true exit=${exitCode} snapshot=${before.slice(0, 12)} duration_ms=${duration}`
  );
  const pass = exitCode === 0 && snapshotStable;
  console.log(
    `verify: ${pass ? 'PASS' : 'FAIL'} source_snapshot=${before.slice(0, 12)} exit=${exitCode} duration_ms=${duration} log_sha256=${logHash.slice(0, 12)} session_id=${sid}`
  );
  if (!snapshotStable) {
    console.error('compile-verify: 编译执行期间源码快照发生变化，证据无效；请排查构建命令后重跑。');
  }
  if (!pass) {
    if (res.error) console.error(`compile-verify: 启动命令失败：${res.error.message}`);
    process.exitCode = exitCode === 0 ? 1 : exitCode;
  }
}

function cmdSkip(args) {
  const sid = requireSession(args);
  const reason = String(args.flags.reason || '').trim() || 'skip';
  const snapshot = computeSourceSnapshot(PROJECT_ROOT);
  const baseline = readBaseline(sid);
  const changed = usableBaseline(baseline)
    ? snapshot !== baseline.source_snapshot
    : hasProtectedGitChanges(PROJECT_ROOT);
  if (changed) {
    appendLog(`VERIFY-SKIP-DENY sid=${sid} reason=${reason}`);
    console.error('verify: SKIP 拒绝：本会话改动了源码/构建文件，请用 run 执行编译并写戳。');
    process.exitCode = 1;
    return;
  }
  const stamp = {
    version: STAMP_VERSION,
    session_id: sid,
    ts: Date.now(),
    need_compile: false,
    reason,
    command: '',
    exit_code: 0,
    duration_ms: 0,
    source_snapshot: snapshot,
    snapshot_algo: SNAPSHOT_ALGO,
    snapshot_stable: true,
    log_path: '',
    log_sha256: '',
    log_tail: '',
    executor: 'skip-v2'
  };
  writeStamp(sid, stamp);
  appendLog(
    `VERIFY-RECORD sid=${sid} mode=skip need=false snapshot=${snapshot.slice(0, 12)}`
  );
  console.log(
    `verify: SKIP source_snapshot=${snapshot.slice(0, 12)} reason=${reason} session_id=${sid}`
  );
}

function cmdCheck(args) {
  if (args.flags.latest) {
    appendLog('VERIFY-CHECK FAIL mode=latest reason=latest-removed');
    console.error(
      'verify: FAIL --latest 已移除（不再有全局 latest.json，避免多会话互相覆盖）；请用 --session <编码会话 sid>'
    );
    process.exitCode = 1;
    return;
  }
  const rawSession = args.flags.session;
  if (!rawSession) {
    console.error(
      'verify: FAIL 缺 --session；用法：compile-verify-stamp.mjs check --session <编码会话 sid>（已移除 --latest）'
    );
    process.exitCode = 1;
    return;
  }
  const sid = getSessionId(rawSession);
  if (!sid) throw new Error('--session 缺值');
  const sourceLabel = `session=${sid}`;
  const stamp = readStamp(sid);
  if (!stamp) {
    appendLog(`VERIFY-CHECK FAIL ${sourceLabel} reason=缺证据戳`);
    console.error(`verify: FAIL 缺证据戳（${sourceLabel}）`);
    process.exitCode = 2;
    return;
  }
  const current = computeSourceSnapshot(PROJECT_ROOT);
  const v = verifyStamp(stamp, current);
  if (!v.ok) {
    appendLog(`VERIFY-CHECK FAIL ${sourceLabel} reason=${v.reason}`);
    console.error(`verify: FAIL ${v.reason}`);
    process.exitCode = 2;
    return;
  }
  appendLog(
    `VERIFY-CHECK PASS ${sourceLabel} need=${stamp.need_compile} snapshot=${current.slice(0, 12)}`
  );
  const kind = stamp.need_compile === false ? 'SKIP' : 'PASS';
  console.log(
    `verify: ${kind} (${v.reason}) source_snapshot=${current.slice(0, 12)} session=${stamp.session_id || '?'} executor=${stamp.executor}`
  );
}

function main() {
  const args = parseArgs(process.argv.slice(2));
  const mode = (args._[0] || '').toLowerCase();
  if (mode === 'run') return cmdRun(args);
  if (mode === 'skip') return cmdSkip(args);
  if (mode === 'check') return cmdCheck(args);
  if (mode === 'record') {
    console.error(
      '❌ record --need/--exit 自证接口已删除；请改用 run（执行编译）或 skip（仅文档改动，脚本会校验）。'
    );
    process.exit(1);
  }
  console.error(
    '用法：compile-verify-stamp.mjs run --reason "..." [--session SID] -- <命令及参数>\n' +
      '      compile-verify-stamp.mjs skip --reason "..." [--session SID]\n' +
      '      compile-verify-stamp.mjs check --session SID'
  );
  process.exit(1);
}

function isMain() {
  try {
    const entry = process.argv[1] ? realpathSync(process.argv[1]) : '';
    const self = realpathSync(fileURLToPath(import.meta.url));
    return entry === self;
  } catch {
    return true;
  }
}

if (isMain()) {
  try {
    main();
  } catch (e) {
    console.error(`❌ ${e.message || e}`);
    process.exit(1);
  }
}
