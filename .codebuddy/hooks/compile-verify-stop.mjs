#!/usr/bin/env node
/**
 * 编译完成门 · Stop hook —— kmp-scene-3d（参数见 .codebuddy/workflow.json）
 *
 * - 仅 role-<sid>=coding 时执法；调用 compile-verify-stamp.mjs 的 evaluateVerify(sid)。
 * - 判定：相对本会话 baseline 有源码/构建改动 → 必须有有效 run-v2 PASS 戳（快照一致 + exit 0 + 日志哈希匹配）；
 *   无源码改动 → 放行；旧/无 algo baseline 视为缺失并回退 git 检查；role 过期会在 evaluateVerify 里写 VERIFY-ROLE-EXPIRED 后按原语义放行。
 * - review 门：role=coding + 会话模式 plan（用户消息含按计划执行/按计划行事/接受计划/执行计划）+
 *   need_compile=true + workflow.json 的 skills.review 非空时，要求 reviews_dir 下存在晚于编译证据戳、结论为
 *   「通过 / 有条件通过」的 review-*.md，否则 Stop deny（不设保险丝）；direct（1/直接改/最小改动/速速改）免 review。
 *   无人看管口径：打回 / 有条件通过都由编码侧自动修（各最多 2 轮）再复审，审查门本身不等人。
 * - 同一 session 连续 deny ≥ 3 → 放行并记 VERIFY-OVERRIDE（防 Stop 死循环）。
 * - 异常 fail-open。CODING_GATE=off / .gate-off → 放行。
 */
import { readFileSync, readdirSync, statSync } from 'node:fs';
import { join } from 'node:path';
import {
  appendLog,
  gateOff,
  PROJECT_ROOT,
  WORKFLOW,
  readActiveRole,
  resolveSessionId,
  getMode,
  readStamp,
  bumpVerifyDeny,
  clearVerifyDeny
} from './lib-gate.mjs';
import { evaluateVerify } from './compile-verify-stamp.mjs';

const MAX_DENY = 3;
const REVIEWS_DIR = join(PROJECT_ROOT, ...(WORKFLOW.docs?.reviews_dir || 'docs/reviews').split('/'));
const DEFAULT_COMPILE = (WORKFLOW.compile?.default_command || ['./gradlew', 'compileDebugKotlinAndroid']).join(' ');

function readReviewSkill() {
  return String(WORKFLOW.skills?.review || '').trim();
}

/**
 * review 完成门：仅 plan 模式 + coding 角色 + need_compile=true + review_skill 非空时强制。
 * 要求 reviews_dir 存在晚于本次编译证据戳、结论为「通过 / 有条件通过」的 review-*.md。
 */
function evaluateReviewGate(sid) {
  const role = readActiveRole(sid, { touch: false });
  if (role !== 'coding') {
    return { ok: true, reason: `role=${role || 'none'}` };
  }
  const reviewSkill = readReviewSkill();
  if (!reviewSkill) {
    return { ok: true, reason: 'review_skill empty' };
  }
  const mode = getMode(sid);
  if (mode !== 'plan') {
    return { ok: true, reason: `mode=${mode || 'none'}（直接改/最小改动免 review）` };
  }
  const stamp = readStamp(sid);
  if (!stamp || stamp.need_compile !== true) {
    return { ok: true, reason: 'need_compile=false（无源码/构建改动）' };
  }
  const stampTs = Number(stamp.ts) || 0;
  let files = [];
  try {
    files = readdirSync(REVIEWS_DIR).filter((f) => /^review-.*\.md$/.test(f));
  } catch {
    files = [];
  }
  for (const f of files) {
    const fp = join(REVIEWS_DIR, f);
    try {
      const st = statSync(fp);
      if (st.mtimeMs + 1000 < stampTs) continue;
      const txt = readFileSync(fp, 'utf8');
      const m = /结论\*{0,2}\s*[：:]\s*\*{0,2}\s*(打回|有条件通过|通过)/.exec(txt);
      if (m && m[1] !== '打回') {
        return { ok: true, reason: `report=${f} conclusion=${m[1]}` };
      }
    } catch {
      /* 单个报告读取失败继续找其它报告 */
    }
  }
  return {
    ok: false,
    reason:
      `review 完成门（Stop）：会话模式为 plan（按计划行事），本次源码/构建改动必须先完成 ${reviewSkill} 独立 review；` +
      `${WORKFLOW.docs?.reviews_dir || 'docs/reviews'}/ 下未找到修改时间晚于本次编译证据戳且结论为「通过 / 有条件通过」的 review-*.md。` +
      `请派具备 Write + Bash 的独立子 Agent（设 max_turns 上限）执行 ${reviewSkill}：` +
      `子 Agent 将报告写到 .codebuddy/hooks/.state/review-outbox/review-<task-id>.md（不直接写 reviews 目录），` +
      `再由主会话执行 sh .codebuddy/hooks/run-hook.sh .codebuddy/hooks/review-publish.mjs publish --task <task-id> 受控落盘；` +
      `结论为打回 / 有条件通过时按编码 skill 自动修（P0 / P1，各最多 2 轮）→ 重新编译写戳 → 复审 -r2；` +
      `不要自行伪造报告或跳过。`
  };
}

function emit(payload) {
  process.stdout.write(JSON.stringify(payload));
  process.exit(0);
}

function allow(extra) {
  emit({ continue: true, ...(extra || {}) });
}

function deny(reason) {
  emit({
    continue: false,
    hookSpecificOutput: {
      hookEventName: 'Stop',
      permissionDecision: 'deny',
      permissionDecisionReason: reason
    },
    stopReason: reason
  });
}

try {
  if (gateOff()) {
    allow();
  }

  let input = {};
  try {
    input = JSON.parse(readFileSync(0, 'utf8'));
  } catch {
    allow();
  }

  const event = input.hook_event_name || 'Stop';
  if (event !== 'Stop') {
    allow();
  }

  const sid = resolveSessionId(input.session_id);
  const result = evaluateVerify(sid);

  if (result.ok) {
    clearVerifyDeny(sid);
    appendLog(`VERIFY-STOP allow sid=${sid} reason=${result.reason}`);
    const review = evaluateReviewGate(sid);
    if (!review.ok) {
      appendLog(`REVIEW-STOP deny sid=${sid} reason=${review.reason}`);
      deny(review.reason);
    }
    appendLog(`REVIEW-STOP allow sid=${sid} reason=${review.reason}`);
    allow();
  }

  const times = bumpVerifyDeny(sid, MAX_DENY);
  if (times >= MAX_DENY) {
    appendLog(`VERIFY-OVERRIDE sid=${sid} times=${times} reason=${result.reason}`);
    allow({
      systemMessage:
        `编译完成门：已连续拒绝 ${times} 次，保险丝放行（VERIFY-OVERRIDE）。` +
        `原因：${result.reason}。审查仍可能挂 P0-compile-verify。`
    });
  }

  const wrap = 'sh .codebuddy/hooks/run-hook.sh .codebuddy/hooks/compile-verify-stamp.mjs';
  const reason =
    `编译完成门（Stop）：${result.reason}。` +
    `请：1) 改了源码/构建：先执行 ${wrap} run --reason "<一句>" [--session ${sid}] -- <编译命令>（默认全 target：${DEFAULT_COMPILE}；改了 kmp-ktx2-native 时另跑其 build-android.sh）；` +
    `2) 仅文档/非源码改动：${wrap} skip --reason "<一句>" [--session ${sid}]；` +
    `3) 可执行 ${wrap} check --session ${sid} 自检；然后重试结束。` +
    `（第 ${times}/${MAX_DENY} 次拒绝；达上限将保险丝放行）`;

  appendLog(`VERIFY-STOP deny sid=${sid} times=${times} reason=${result.reason}`);
  deny(reason);
} catch (e) {
  appendLog(`VERIFY-STOP fail-open err=${e && e.message}`);
  emit({ continue: true });
}
