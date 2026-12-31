#!/usr/bin/env node
/**
 * 编码前确认闸 · 解锁 / 开关 / 角色 / 清理工具
 *
 * 用法：
 *   sh .codebuddy/hooks/run-hook.sh .codebuddy/hooks/gate-unlock.mjs              # 查看状态
 *   sh .codebuddy/hooks/run-hook.sh .codebuddy/hooks/gate-unlock.mjs on           # 解锁本轮（仅用户本人 TTY 确认；AI/非交互调用拒绝）
 *   sh .codebuddy/hooks/run-hook.sh .codebuddy/hooks/gate-unlock.mjs off          # 立即恢复拦截（并清理计数、解锁与角色标记）
 *   sh .codebuddy/hooks/run-hook.sh .codebuddy/hooks/gate-unlock.mjs disable      # 【彻底关闭】本机本项目不再拦截（仅用户本人 TTY 确认）
 *   sh .codebuddy/hooks/run-hook.sh .codebuddy/hooks/gate-unlock.mjs enable       # 【恢复】重新开启拦截（仅用户本人 TTY 确认）
 *   sh .codebuddy/hooks/run-hook.sh .codebuddy/hooks/gate-unlock.mjs role coding  # 标记当前会话角色=编码（按 sid 隔离；顺带 prune）
 *   sh .codebuddy/hooks/run-hook.sh .codebuddy/hooks/gate-unlock.mjs role review  # 标记当前会话角色=审核（按 sid 隔离；顺带 prune）
 *   sh .codebuddy/hooks/run-hook.sh .codebuddy/hooks/gate-unlock.mjs role off     # 清除当前会话角色（ACL 不生效）
 *   sh .codebuddy/hooks/run-hook.sh .codebuddy/hooks/gate-unlock.mjs prune        # 清理过期临时标记/旧证据（保留当前会话与保留期内证据）
 *
 * 会话 sid 取值：--session SID 优先，其次 CODEBUDDY_SESSION_ID / CLAUDE_SESSION_ID；
 * 取不到 sid 时 role 写入直接报错，不落项目级全局 role（旧全局 role 文件不再读取）。
 *
 * 平时无需手动执行：在对话里回 `1` / 「直接改」/「接受计划」/「继续」等放行词会自动解锁（裸 `2`/`3` 不解锁）。
 * 轻量闸口径（kmp-scene-3d）：放行词命中一次即**整会话有效**（TTL 见 .codebuddy/workflow.json，默认 12 小时），
 * 新的用户消息不再重新上锁；没有放行词时业务源码也不拦（只提醒一次「先写 Plan」），只有闸门自身文件需要放行词。
 * `disable` 会创建一个本地开关文件（已 gitignore，不会被提交），
 * 与 `export CODING_GATE=off` 等价，但对从 Dock 启动的 IDE 同样有效。
 */
import { writeFileSync, readdirSync, statSync, existsSync, readSync, rmSync } from 'node:fs';
import {
  OFF_FILE,
  projectDir,
  STATE_DIR,
  UNLOCK_MANUAL,
  UNLOCK_TTL_MS,
  getSessionId,
  getRootSessionId,
  rolePath,
  readActiveRole,
  setRole,
  clearRole,
  touchManualUnlock,
  clearAllGuardMarkers,
  pruneStale,
  appendLog
} from './lib-gate.mjs';

const ROLES = new Set(['coding', 'review']);
const TTL_MS = UNLOCK_TTL_MS;

const sessionFlagIdx = process.argv.indexOf('--session');
const sessionArg = sessionFlagIdx >= 0 ? process.argv[sessionFlagIdx + 1] || '' : '';
const sid = getSessionId(sessionArg);

const mode = (process.argv[2] || '').toLowerCase();
const arg = (process.argv[3] || '').toLowerCase();

/**
 * 仅允许用户本人在交互式终端（TTY）确认执行 on / disable / enable。
 * AI 的 Bash 工具非 TTY，直接拒绝，杜绝 AI 自行解锁编码闸。
 */
function confirmFromTty(action) {
  if (!process.stdin.isTTY) {
    console.error(`❌ 拒绝：${action} 仅允许用户本人在交互式终端（TTY）确认执行；AI/非交互脚本不得调用。`);
    console.error('   如用户已放行，请在对话回复 1 / 直接改 / 按计划执行 / 继续，由 UserPromptSubmit 自动整会话解锁。');
    process.exitCode = 1;
    return false;
  }
  process.stdout.write(`确认执行 ${action}？请输入 yes 后回车：`);
  let input = '';
  try {
    const buf = Buffer.alloc(64);
    while (!input.includes('\n')) {
      const n = readSync(0, buf, 0, buf.length, null);
      if (n <= 0) break;
      input += buf.toString('utf8', 0, n);
    }
  } catch {
    return false;
  }
  if (input.trim().toLowerCase() !== 'yes') {
    console.error('❌ 未确认，已取消');
    process.exitCode = 1;
    return false;
  }
  return true;
}

function listFiles() {
  try {
    return readdirSync(STATE_DIR).filter((f) => f !== 'log' && f !== 'review-outbox');
  } catch {
    return [];
  }
}

function statusOf(file) {
  try {
    const left = Math.round((TTL_MS - (Date.now() - statSync(file).mtimeMs)) / 1000);
    return left > 0 ? `有效，剩余约 ${Math.ceil(left / 60)} 分钟` : '已过期';
  } catch {
    return '不存在';
  }
}

function requireSid() {
  if (sid) return true;
  console.error('❌ 无法识别当前会话（缺 CODEBUDDY_SESSION_ID / CLAUDE_SESSION_ID；可传 --session SID）');
  process.exitCode = 1;
  return false;
}

function runPrune() {
  const r = pruneStale({ sid });
  return r;
}

if (mode === 'role') {
  if (arg === 'off') {
    if (!requireSid()) {
      /* 已打印错误 */
    } else if (clearRole(sid)) {
      console.log(`🧹 已清除当前会话角色标记（sid=${sid}；ACL 不生效）`);
    } else {
      console.log(`当前会话（sid=${sid}）本来就没有角色标记`);
    }
  } else if (ROLES.has(arg)) {
    if (requireSid()) {
      setRole(sid, arg);
      const envSid = String(
        process.env.CODEBUDDY_SESSION_ID || process.env.CLAUDE_SESSION_ID || ''
      ).trim();
      const rootSid = getRootSessionId();
      const rootNote =
        rootSid && envSid && rootSid !== envSid
          ? ` root=${rootSid} env_sid=${envSid}`
          : '';
      appendLog(`ROLE sid=${sid} role=${arg}${rootNote}`);
      console.log(`🏷️ 已标记会话角色：${arg}（sid=${sid}；${Math.round(TTL_MS / 3600000)} 小时有效，活跃会话自动续期）`);
      console.log(`   标记文件：${rolePath(sid)}`);
      const pr = runPrune();
      const total = pr.tmpRemoved + pr.stateRemoved + pr.legacyRemoved;
      if (total > 0) {
        console.log(
          `🧹 已顺带清理过期项：状态标记 ${pr.tmpRemoved} 个、证据 ${pr.stateRemoved} 个、遗留 ${pr.legacyRemoved} 个`
        );
      }
    }
  } else {
    console.log('用法：gate-unlock.mjs role coding | review | off [--session SID]');
    process.exitCode = 1;
  }
} else if (mode === 'prune') {
  const pr = runPrune();
  console.log(
    `🧹 已清理：状态标记 ${pr.tmpRemoved} 个、证据文件 ${pr.stateRemoved} 个、遗留文件 ${pr.legacyRemoved} 个（保留当前会话与保留期内证据）`
  );
} else if (mode === 'on') {
  if (confirmFromTty('gate-unlock.mjs on（手动解锁本轮）')) {
    touchManualUnlock();
    appendLog(`MANUAL-ON sid=${sid || 'unknown'} tty=true`);
    console.log(`✅ 已解锁：整会话有效（${Math.round(TTL_MS / 3600000)} 小时），新消息不重新上锁；本项目本机全部会话`);
    console.log(`   标记文件：${UNLOCK_MANUAL}`);
  }
} else if (mode === 'off') {
  const n = clearAllGuardMarkers();
  console.log(`🔒 已恢复拦截，清理了 ${n} 个标记/角色文件`);
} else if (mode === 'disable') {
  if (confirmFromTty('gate-unlock.mjs disable（彻底关闭确认闸）')) {
    writeFileSync(OFF_FILE, `${new Date().toISOString()}\n关闭者：本机用户\n`);
    console.log('⛔ 已彻底关闭本项目的编码前确认闸（本机生效）');
    console.log(`   开关文件：${OFF_FILE}（已 gitignore，不会被提交）`);
    console.log('   重新开启：sh .codebuddy/hooks/run-hook.sh .codebuddy/hooks/gate-unlock.mjs enable');
  }
} else if (mode === 'enable') {
  if (confirmFromTty('gate-unlock.mjs enable（重新开启确认闸）')) {
    try {
      rmSync(OFF_FILE);
      console.log('✅ 已重新开启拦截（开关文件已删除）');
    } catch {
      console.log('拦截本来就是开启状态（开关文件不存在）');
    }
  }
} else {
  const envOff = (process.env.CODING_GATE || '').toLowerCase() === 'off';
  const fileOff = existsSync(OFF_FILE);
  console.log('编码前确认闸 · 状态');
  console.log(`  项目目录：${projectDir}`);
  console.log(`  状态目录：${STATE_DIR}`);
  console.log(`  闸门开关：${envOff || fileOff ? '⛔ 已关闭' : '🟢 开启'}`);
  if (fileOff) console.log(`    · 开关文件存在：${OFF_FILE}`);
  if (envOff) console.log('    · 环境变量 CODING_GATE=off');
  console.log(`  手动解锁：${statusOf(UNLOCK_MANUAL)}`);
  const currentRole = sid ? readActiveRole(sid, { touch: false }) : '';
  const currentRoleFile = sid ? rolePath(sid) : '';
  console.log(
    `  当前会话：${sid || '未识别'}　角色：${
      currentRole
        ? `${currentRole}（${statusOf(currentRoleFile)}）`
        : currentRoleFile && existsSync(currentRoleFile)
          ? '已过期（ACL 不生效）'
          : '未设置（ACL 不生效）'
    }`
  );
  const files = listFiles();
  console.log(`  标记文件：${files.length} 个`);
  for (const f of files) console.log(`    · ${f}`);
  console.log('');
  console.log('  清理：可执行 prune 清理过期状态标记/旧证据（标记 24h / 证据 30d，保留当前会话与 log）');
  console.log(
    '  用法：gate-unlock.mjs on | off | disable | enable | prune | role <coding|review|off> [--session SID]'
  );
}
