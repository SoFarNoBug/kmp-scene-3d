#!/usr/bin/env node
/**
 * 编码闸（轻量版）· PreToolUse / PostToolUse / UserPromptSubmit hook —— kmp-scene-3d
 * 项目级：随 git 提交。Node ESM，零第三方依赖（需 node ≥ 18）。参数见 .codebuddy/workflow.json。
 *
 * 口径（2026-12-30 用户裁定）：本仓长任务经常无人看管，编码闸必须轻量——
 *  - 放行词（按计划行事 / 继续 / 速速改 / 直接改 / 1 …）命中一次 → 整会话解锁（TTL 见 workflow.json，默认 12h），
 *    新的用户消息**不再**重新上锁；
 *  - 没有放行词也**不拦**业务源码 / 配置写入，只在首次受保护写入时提醒一次「先写 Plan」；
 *  - 唯一例外：闸门自身文件（settings.json / workflow.json / hooks/**）仍需放行词，防止 AI 自行改闸。
 *
 * ── 事件分工 ──────────────────────────────────────────────
 *  UserPromptSubmit：读用户原话 → 命中放行词则整会话解锁；记录会话模式（plan / direct，Stop 审查门用）
 *  PreToolUse      ：shell 防绕过 + 角色 ACL + 闸门自身文件确认；其余写入放行（可选提醒）
 *  PostToolUse     ：仅记日志
 *
 * ── ACL（按会话角色禁写，先于路径豁免判定；正则来自 workflow.json 的 acl.*）──
 *  角色由 `gate-unlock.mjs role coding|review` 写入当前会话 `role-<sid>`（有效期 = 会话 TTL，活跃会话滑动续期）
 *  coding：禁写 docs/reviews/
 *  review：禁写模块源码、Gradle 构建、Cargo、CHANGELOG.md
 *  ACL deny 不受解锁影响；仅手动解锁（`gate-unlock.mjs on`）可覆盖，并记 ACL-OVERRIDE 审计行。
 *
 * ── AI 禁止自行关闭 / 绕过闸门 ────────────────────────────
 *  PreToolUse 拦截 shell 调用 gate-unlock on/disable/enable、CODING_GATE=off、写 .gate-off、
 *  以及用 shell 重定向 / sed / tee / mv / cp / rm 改写闸门自身文件；命中记 GATE-TAMPER 并 deny，
 *  本轮后续写代码 / 闸门文件一律拒绝（GATE-BYPASS）。
 *
 * ── 临时关闭整套闸门 ───────────────────────────────────────
 *  环境变量 CODING_GATE=off 或文件 .codebuddy/hooks/.gate-off（仅用户本人 TTY 执行 gate-unlock disable）
 *
 * 红线：stdout 只允许一个 JSON；日志写 .codebuddy/hooks/.state/log；脚本异常一律 fail-open。
 */
import { readFileSync, existsSync } from 'node:fs';
import {
  PROJECT_ROOT,
  WORKFLOW,
  appendLog,
  gateOff,
  isUnlockPrompt,
  readActiveRole,
  toProjectRel,
  computeSourceSnapshot,
  SNAPSHOT_ALGO,
  resolveSessionId,
  resetTurnState,
  isUnlocked,
  isManualUnlocked,
  touchSessionUnlock,
  setMode,
  setTamper,
  hasTamper,
  readBaseline,
  writeBaseline,
  remindedPath,
  writeStateText
} from './lib-gate.mjs';

// ── 紧急开关：命中任一即整套闸门失效（不改任何被跟踪的文件）──
if (gateOff()) {
  process.stdout.write(JSON.stringify({ continue: true }));
  process.exit(0);
}

const PLAN_MODE_RE = /(按计划执行|按计划行事|接受计划|执行计划)/;
const DIRECT_MODE_RE = /(^\s*1\s*[.。!！]*\s*$|(?:^|[；;，,])\s*1\s*[.。!！]*\s*$|直接改|直接开始|最小改动|速速改|速速开工|跳过确认|不用问)/;

/** 明确的写文件工具名（IDE 与 CLI 两套命名混用，实测都出现过） */
const WRITE_TOOLS = new Set([
  'Write', 'Edit', 'write_to_file', 'replace_in_file',
  'multi_edit', 'multiEdit', 'apply_patch', 'create_file', 'write_file', 'edit_file',
  'str_replace', 'str_replace_editor', 'delete_file', 'deleteFile', 'remove_file',
  'move_file', 'rename_file', 'copy_file', 'save_file', 'notebook_edit'
]);

/** 名字含写关键词但并非文件写入的工具，必须排除 */
const NON_FILE_TOOLS = new Set([
  'todo_write', 'todoWrite', 'TodoWrite',
  'plan_create', 'plan_update', 'create_plan', 'update_plan',
  'team_create', 'team_delete', 'team_join', 'TaskCreate', 'TaskUpdate'
]);

const WRITE_KEYWORD = /(write|edit|create|delete|remove|rename|move|patch|apply|save|str_replace)/i;

function isWriteTool(name) {
  if (!name) return false;
  if (NON_FILE_TOOLS.has(name)) return false;
  if (WRITE_TOOLS.has(name)) return true;
  return WRITE_KEYWORD.test(name);
}

/** 闸门自身文件：settings.json / workflow.json / hooks 目录 —— 需要放行词，AI 不得自行改 */
const GATE_PATHS = ['/.codebuddy/settings.json', '/.codebuddy/workflow.json', '/.codebuddy/hooks/'];

/** 路径豁免片段：命中即视为非代码文件（免提醒） */
const EXEMPT_SEGMENTS = ['/tmp/', '/memory/', '/docs/', '/.git/'];

/** 非代码文本扩展名：命中即视为非代码文件 */
const ALLOW_EXT = new Set(['.md', '.markdown', '.txt', '.log', '.json', '.csv', '.mdc']);

function extOf(p) {
  const i = p.lastIndexOf('.');
  if (i < 0) return '';
  const slash = Math.max(p.lastIndexOf('/'), p.lastIndexOf('\\'));
  if (i < slash) return '';
  return p.slice(i).toLowerCase();
}

/** review outbox（审核子 Agent 报告初稿）：免闸，不受 GATE_PATHS 影响 */
function isOutboxMd(p) {
  return (
    extOf(p) === '.md' &&
    (p.includes('/.codebuddy/hooks/.state/review-outbox/') || p.includes('\\.codebuddy\\hooks\\.state\\review-outbox\\'))
  );
}

/** 是否闸门自身文件（需放行词） */
function isGateSelf(p) {
  if (!p || isOutboxMd(p)) return false;
  return GATE_PATHS.some((g) => p.includes(g));
}

/** 是否代码 / 配置类文件（默认全算，白名单放行） */
function isCodeFile(p) {
  if (!p) return true; // 无路径时保守视为代码
  if (isGateSelf(p)) return true;
  if (EXEMPT_SEGMENTS.some((seg) => p.includes(seg))) return false;
  if (ALLOW_EXT.has(extOf(p))) return false;
  return true;
}

const log = appendLog;

function emit(payload) {
  process.stdout.write(JSON.stringify(payload));
  process.exit(0);
}

function allow(event, extra) {
  emit(
    event === 'PreToolUse'
      ? { continue: true, hookSpecificOutput: { hookEventName: 'PreToolUse', permissionDecision: 'allow' }, ...(extra || {}) }
      : { continue: true, ...(extra || {}) }
  );
}

/** coding 会话首次受保护写前抓取源码快照基线（旧算法 / 无 algo 的 baseline 会刷新） */
function ensureBaseline(sid) {
  if (!sid) return;
  try {
    const current = readBaseline(sid);
    if (current && current.algo === SNAPSHOT_ALGO && current.source_snapshot) return;
    writeBaseline(sid, {
      session_id: sid,
      ts: Date.now(),
      algo: SNAPSHOT_ALGO,
      source_snapshot: computeSourceSnapshot(PROJECT_ROOT)
    });
  } catch {
    /* 基线抓取失败不阻塞主流程；Stop 会走 git 兜底 */
  }
}

/** 角色 ACL：正则来自 workflow.json；相对路径小写匹配 */
const ACL_CODING = (WORKFLOW.acl?.coding_deny || ['^docs/reviews/']).map((re) => new RegExp(re, 'i'));
const ACL_REVIEW = (WORKFLOW.acl?.review_deny || ['^docs/reviews/']).map((re) => new RegExp(re, 'i'));

function isAclDenied(role, rel) {
  if (role === 'coding') return ACL_CODING.some((re) => re.test(rel));
  if (role === 'review') return ACL_REVIEW.some((re) => re.test(rel));
  return false;
}

function aclDeny(role, path, tool) {
  const extra =
    role === 'review' && path.toLowerCase().startsWith('docs/reviews/')
      ? ' 审核子 Agent 请把报告写到 `.codebuddy/hooks/.state/review-outbox/`，由主会话执行 `review-publish.mjs publish --task <task-id>` 受控落盘。'
      : '';
  emit({
    continue: false,
    hookSpecificOutput: {
      hookEventName: 'PreToolUse',
      permissionDecision: 'deny',
      permissionDecisionReason:
        `ACL: ${role} cannot write ${path}（${tool}）。该路径对「${role}」角色禁写，` +
        `请停止写入并在回报中说明，交回用户或对应角色处理；不要通过改写法绕过。${extra}`
    }
  });
}

function denyGateSelf(target, tool) {
  emit({
    continue: false,
    hookSpecificOutput: {
      hookEventName: 'PreToolUse',
      permissionDecision: 'deny',
      permissionDecisionReason:
        `编码闸：本次操作（${tool}）被阻止——目标是闸门自身文件：${target || '(未识别路径)'}。\n` +
        `【规则】.codebuddy/settings.json、workflow.json、hooks/** 是编码闸 / 编译门 / 审查门的实现，` +
        `本会话尚未命中放行词，不能由 AI 自行改动。\n` +
        `【下一步】请停止改文件，向用户说明要改闸门的哪一处、为什么，然后结束本轮；` +
        `用户回复「继续」「1」「直接改」等放行词后，hook 自动整会话解锁，再继续。` +
        `不要用 shell 重定向 / sed / mv / cp 绕过（会被 GATE-TAMPER 拦截并锁定本轮写入）。`
    }
  });
}

// ── shell 防绕过：拦截 AI 自行解锁 / 关闭 / 改写闸门 ─────────
const SHELL_TOOLS = new Set([
  'Bash', 'bash', 'Shell', 'shell', 'Terminal', 'terminal', 'execute_command', 'run_command'
]);
const SHELL_TOOL_RE = /(^|[^A-Za-z])(bash|shell|terminal|execute_command|run_command|exec_command)([^A-Za-z]|$)/i;
const GATE_FILE_IN_SHELL = /\.codebuddy\/(settings\.json|workflow\.json|hooks\/)/;

function isShellTool(name) {
  if (!name) return false;
  return SHELL_TOOLS.has(name) || SHELL_TOOL_RE.test(name);
}

function shellCommandOf(ti) {
  return [ti.command, ti.cmd, ti.script, ti.input].find((v) => typeof v === 'string') || '';
}

/**
 * shell 写闸门自身文件：按命令段识别「写动作 + 闸门路径」：
 *  - 重定向 `>` / `>>` 后紧跟闸门路径；
 *  - `tee`、`sed -i` 的参数含闸门路径；
 *  - rm / mv / cp 的参数含闸门路径。
 * 纯读取（cat / grep / diff / node 运行）不拦。
 */
function shellWritesGateFile(cmd) {
  for (const raw of String(cmd || '').split(/&&|\|\||[;|\n]/)) {
    const seg = raw.trim();
    if (!seg || !GATE_FILE_IN_SHELL.test(seg)) continue;
    const redirect = seg.match(/(?:^|[^>&])>{1,2}\s*(?:"[^"]*"|'[^']*'|[^\s;&|]*)/);
    if (redirect && GATE_FILE_IN_SHELL.test(redirect[0])) return true;
    if (/\bsed\b[^|]*\s(-[A-Za-z]*i[A-Za-z]*|--in-place\S*)\b/.test(seg)) return true;
    if (/\b(rm|mv|cp|tee|truncate|install|dd)\b/.test(seg)) return true;
    if (/\bgit\s+(checkout|restore|stash\s+pop|apply|reset)\b/.test(seg)) return true;
  }
  return false;
}

function detectGateTamper(cmd) {
  const c = String(cmd || '');
  const gateVars = new Set();
  for (const raw of c.split(/&&|\|\||[;|\n]/)) {
    const seg = raw.trim();
    if (!seg) continue;
    for (const m of seg.matchAll(/\b([A-Za-z_]\w*)=("[^"]*"|'[^']*'|[^\s;&|]+)/g)) {
      if (m[2].includes('gate-unlock')) gateVars.add(m[1]);
    }
    const usesGateVar = [...gateVars].some((v) => new RegExp(`\\$\\{?${v}\\b`).test(seg));
    const invokesGate = /gate-unlock(?:\.mjs)?\b/.test(seg) || usesGateVar;
    if (invokesGate && /\b(on|disable|enable)\b/.test(seg)) return 'gate-unlock on/disable/enable';
  }
  if (/CODING_GATE\s*=\s*['"]?off['"]?/i.test(c)) return 'CODING_GATE=off';
  if (/\.codebuddy\/hooks\/\.gate-off\b/.test(c)) return '.gate-off tamper';
  if (shellWritesGateFile(c)) return 'shell write gate files';
  return '';
}

function plainTamperReason(reason) {
  if (reason === 'gate-unlock on/disable/enable') return 'AI 想自己解锁或关闭编码闸';
  if (reason === 'CODING_GATE=off') return 'AI 想通过改环境变量关闭编码闸';
  if (reason === '.gate-off tamper') return 'AI 想通过写标记文件关闭编码闸';
  if (reason === 'shell write gate files') return 'AI 想用 shell 直接改写闸门自身文件（settings.json / workflow.json / hooks）';
  return 'AI 想绕过编码闸';
}

function denyGateTamper(tool, reason) {
  emit({
    continue: false,
    hookSpecificOutput: {
      hookEventName: 'PreToolUse',
      permissionDecision: 'deny',
      permissionDecisionReason:
        `刚才的操作被编码闸拦下了，没有改动任何文件。\n` +
        `原因：${plainTamperReason(reason)}。\n` +
        `这是保护机制：闸门的开关只能由用户本人操作。` +
        `如确需改闸门，请向用户说明并等用户回复「继续」「1」等放行词。`
    }
  });
}

function denyBypass(tool) {
  emit({
    continue: false,
    hookSpecificOutput: {
      hookEventName: 'PreToolUse',
      permissionDecision: 'deny',
      permissionDecisionReason:
        `刚才的写文件操作被编码闸拦下了，没有改动任何文件。\n` +
        `原因：本轮之前出现过一次绕过闸门的尝试，本轮不再允许继续写入受保护文件。` +
        `下一步：请在下一条消息回复「继续」或「1」放行，我再继续。`
    }
  });
}

const REMINDER_TEXT =
  `轻量编码闸：本轮用户消息未命中放行词，默认已放行。若本任务尚无可指认的 Plan 且改动面不是琐碎小改，` +
  `请先按编码 skill 的 Plan 骨架写 ${WORKFLOW.docs?.plans_dir || 'docs/plans'}/<slug>.md 再继续；` +
  `用户说「按计划行事 / 继续 / 速速改 / 直接改」即整会话解锁，不再提示。`;

try {
  const input = JSON.parse(readFileSync(0, 'utf8'));
  const event = input.hook_event_name || 'PreToolUse';
  const sid = resolveSessionId(input.session_id);

  // ── 事件一：UserPromptSubmit —— 命中放行词即整会话解锁；记录会话模式 ──
  if (event === 'UserPromptSubmit') {
    const prompt = input.prompt || '';
    const hit = isUnlockPrompt(prompt);
    const cleared = resetTurnState(sid);
    log(`PROMPT hit=${hit} text="${prompt.slice(0, 80).replace(/\s+/g, ' ')}"`);
    if (cleared > 0) log(`TURN-RESET sid=${sid} cleared=${cleared}`);
    if (hit) {
      const ok = touchSessionUnlock(sid);
      log(`AUTO-UNLOCK sid=${sid} ok=${ok} prompt="${prompt.slice(0, 40)}"`);
    }
    try {
      if (PLAN_MODE_RE.test(prompt)) {
        setMode(sid, 'plan');
        log(`MODE sid=${sid || ''} mode=plan`);
      } else if (DIRECT_MODE_RE.test(prompt)) {
        setMode(sid, 'direct');
        log(`MODE sid=${sid || ''} mode=direct`);
      }
    } catch {
      /* 模式记录失败不阻塞放行；Stop 门禁按无模式处理 */
    }
    allow(event);
  }

  // ── 事件二/三：写文件相关 ──
  const tool = input.tool_name || '';
  const ti = input.tool_input || {};
  const target = ti.filePath || ti.file_path || ti.path || ti.target_file || ti.targetFile || '';

  // 0) shell 防绕过（Bash 等不在写工具名单，必须先判）
  if (event === 'PreToolUse' && isShellTool(tool)) {
    const shellCmd = shellCommandOf(ti);
    const tamper = detectGateTamper(shellCmd);
    if (tamper) {
      setTamper(sid, { reason: tamper, tool });
      log(`GATE-TAMPER sid=${sid || ''} tool=${tool} reason="${tamper}" cmd="${shellCmd.slice(0, 200).replace(/\s+/g, ' ')}"`);
      denyGateTamper(tool, tamper);
    }
    allow(event);
  }

  if (event === 'PostToolUse') {
    if (target) log(`POST ${target}`);
    allow(event);
  }

  // 1) 非写文件工具 → 静默放行
  if (!isWriteTool(tool)) {
    allow(event);
  }
  if (!WRITE_TOOLS.has(tool)) {
    log(`WARN-NEW-WRITE-TOOL tool=${tool} target=${target}`);
  }
  if (!target) {
    log(`SKIP-NO-PATH tool=${tool}`);
    allow(event);
  }

  // 1.5) GATE-BYPASS：本轮出现 GATE-TAMPER 后，拒绝继续写代码 / 闸门文件
  if (hasTamper(sid) && isCodeFile(target)) {
    log(`GATE-BYPASS sid=${sid || ''} tool=${tool} target=${target}`);
    denyBypass(tool);
  }

  // 2) ACL：按会话角色禁写（先于其它判定；仅手动解锁可覆盖并记审计）
  const role = readActiveRole(sid, { touch: true });
  if (role === 'coding' && isCodeFile(target)) {
    ensureBaseline(sid);
  }
  if (role) {
    const rel = toProjectRel(target).toLowerCase();
    if (isAclDenied(role, rel)) {
      if (isManualUnlocked()) {
        log(`ACL-OVERRIDE role=${role} path=${rel} tool=${tool}`);
      } else {
        log(`ACL-DENY role=${role} path=${rel} tool=${tool}`);
        aclDeny(role, rel, tool);
      }
    }
  }

  // 3) 非代码文件 → 放行
  if (!isCodeFile(target)) {
    log(`SKIP-NON-CODE ${target}`);
    allow(event);
  }

  const unlocked = isUnlocked(sid);

  // 4) 闸门自身文件：唯一需要放行词的写入
  if (isGateSelf(target) && !unlocked) {
    log(`GATE-SELF-DENY sid=${sid || ''} target=${target}`);
    denyGateSelf(target, tool);
  }

  // 5) 业务源码 / 配置：不拦；未解锁时本会话提醒一次
  if (!unlocked) {
    try {
      const rp = remindedPath(sid);
      if (rp && !existsSync(rp)) {
        writeStateText(rp, String(Date.now()));
        log(`REMIND sid=${sid || ''} target=${target}`);
        allow(event, { systemMessage: REMINDER_TEXT });
      }
    } catch {
      /* 提醒失败不影响放行 */
    }
  }
  log(`ALLOW ${target} sid=${sid} unlocked=${unlocked}`);
  allow(event);
} catch (e) {
  // fail-open
  log(`ERR ${e && e.message ? e.message : e}`);
  allow('PreToolUse');
}
