#!/usr/bin/env node
/**
 * 审查报告受控发布 —— kmp-scene-3d（复制自 phomemo2，参数见 .codebuddy/workflow.json）
 *
 * 用途：审核子 Agent 不直接写 reviews 目录（ACL 已禁 review 角色直接写），
 * 而是把报告写到统一状态目录的 outbox：`.codebuddy/hooks/.state/review-outbox/review-<task-id>.md`；
 * 主会话在子 Agent 完成后执行本脚本发布到 `<reviews_dir>/review-<task-id>.md`。
 *
 * 用法（经 wrapper 调用）：
 *   sh .codebuddy/hooks/run-hook.sh .codebuddy/hooks/review-publish.mjs publish --task <task-id> [--kind report|device] [--session SID] [--file <outbox>] [--overwrite]
 *
 * --kind report（默认）：outbox review-<task-id>.md → <reviews_dir>/review-<task-id>.md（校验结论行）
 * --kind device：outbox device-check-list-<task-id>.md → <reviews_dir>/device-check-list/<task-id>.md（校验长度，不要求结论行）
 *
 * 约束：
 * - 当前会话角色必须为 review（审核子 Agent 或已完成 role review 的主会话）；
 * - 发布成功后，若 outbox 已无待发布 .md 文件，自动把角色从 review 恢复为 coding（单向，不提升权限）；
 * - 无人看管口径（kmp-scene-3d，2026-12-30）：**不写**「待用户确认」标记——打回 / 有条件通过都由编码 skill
 *   自动修（P0 / P1，各最多 2 轮）再复审，不拦后续改码；
 * - 报告必须含 `结论：通过 / 有条件通过 / 打回`（与 Stop review 门同一正则）；
 * - 目标路径必须落在 reviews_dir 下（或 device-check-list）且为 .md；已存在且内容不同时必须显式 --overwrite（复审用 -r2 后缀）。
 */
import { existsSync, readFileSync, writeFileSync, mkdirSync, renameSync, rmSync, statSync, readdirSync } from 'node:fs';
import { join, resolve, dirname, basename } from 'node:path';
import {
  PROJECT_ROOT,
  WORKFLOW,
  OUTBOX_DIR,
  getSessionId,
  readActiveRole,
  setRole,
  toProjectRel,
  appendLog
} from './lib-gate.mjs';

const CONCLUSION_RE = /结论\*{0,2}\s*[：:]\s*\*{0,2}\s*(打回|有条件通过|通过)/;
const MIN_REPORT_CHARS = 200;

function parseArgs(argv) {
  const out = { _: [], flags: {} };
  for (let i = 0; i < argv.length; i++) {
    const a = argv[i];
    if (a.startsWith('--')) {
      const key = a.slice(2);
      const val = argv[i + 1] && !argv[i + 1].startsWith('--') ? argv[++i] : 'true';
      out.flags[key] = val;
    } else {
      out._.push(a);
    }
  }
  return out;
}

function fail(msg) {
  console.error(`❌ review-publish: ${msg}`);
  process.exitCode = 1;
}

function main() {
  const args = parseArgs(process.argv.slice(2));
  const mode = String(args._[0] || 'publish').toLowerCase();
  if (mode !== 'publish') {
    fail('用法：review-publish.mjs publish --task <task-id> [--session SID] [--file <outbox>] [--overwrite]');
    return;
  }
  const sid = getSessionId(args.flags.session);
  if (!sid) {
    fail('无法识别当前会话（缺 CODEBUDDY_SESSION_ID / BAGGAGE / --session SID）');
    return;
  }
  const role = readActiveRole(sid, { touch: true });
  if (role !== 'review') {
    fail(
      `当前会话角色为「${role || '无'}」，仅 review 角色可发布审查报告；请先由审核子 Agent 执行 role review`
    );
    return;
  }
  const taskRaw = String(args.flags.task || '').trim();
  if (!taskRaw) {
    fail('缺少 --task <task-id>');
    return;
  }
  const kind = String(args.flags.kind || 'report').toLowerCase();
  if (kind !== 'report' && kind !== 'device') {
    fail('--kind 仅支持 report | device');
    return;
  }
  let base = taskRaw.replace(/\.md$/i, '');
  if (base.startsWith('device-check-list-')) base = base.slice('device-check-list-'.length);
  else if (base.startsWith('review-')) base = base.slice('review-'.length);
  base = base.replace(/[^A-Za-z0-9._-]/g, '-');
  const reviewsRel = String(WORKFLOW.docs?.reviews_dir || 'docs/reviews').replace(/\/+$/, '');
  const outDirRel = kind === 'device' ? `${reviewsRel}/device-check-list` : reviewsRel;
  const outBase = kind === 'device' ? base : `review-${base}`;
  const outboxBase = kind === 'device' ? `device-check-list-${base}` : `review-${base}`;
  const outPath = join(PROJECT_ROOT, ...outDirRel.split('/'), `${outBase}.md`);
  const outRel = toProjectRel(outPath).replace(/\\/g, '/');
  const escDir = outDirRel.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
  const outRe = new RegExp(`^${escDir}\\/[\\w.-]+\\.md$`);
  if (!outRe.test(outRel)) {
    fail(`目标路径非法（必须落在 ${outDirRel}/ 且为 .md）：${outRel}`);
    return;
  }

  const srcRaw = String(args.flags.file || '').trim();
  const srcPath = srcRaw
    ? resolve(PROJECT_ROOT, srcRaw)
    : join(OUTBOX_DIR, `${outboxBase}.md`);
  if (!existsSync(srcPath)) {
    fail(
      `未找到待发布文件：${srcPath}\n` +
        `   预期审核子 Agent 写到 ${join(OUTBOX_DIR, `${outboxBase}.md`)}（或通过 --file 指定）`
    );
    return;
  }
  let content = '';
  try {
    if (statSync(srcPath).size > 2 * 1024 * 1024) {
      fail('文件超过 2MB，拒绝发布');
      return;
    }
    content = readFileSync(srcPath, 'utf8');
  } catch (e) {
    fail(`读取失败：${e && e.message}`);
    return;
  }
  const trimmed = content.trim();
  if (trimmed.length < MIN_REPORT_CHARS) {
    fail(`内容过短（${trimmed.length} < ${MIN_REPORT_CHARS} 字符），拒绝发布`);
    return;
  }
  let conclusion = '';
  if (kind === 'report') {
    const m = CONCLUSION_RE.exec(content);
    if (!m) {
      fail('报告缺少结论行（须含 `结论：通过 / 有条件通过 / 打回`）');
      return;
    }
    conclusion = m[1];
  }
  if (existsSync(outPath)) {
    const old = readFileSync(outPath, 'utf8').trim();
    if (old !== trimmed && !args.flags.overwrite) {
      fail(
        `目标已存在且内容不同：${outRel}（覆盖请加 --overwrite；复审请用 --task ${base}-r2）`
      );
      return;
    }
  }
  try {
    mkdirSync(dirname(outPath), { recursive: true });
    const tmp = `${outPath}.tmp-${process.pid}`;
    writeFileSync(tmp, content);
    renameSync(tmp, outPath);
    if (!srcRaw && srcPath.startsWith(OUTBOX_DIR)) {
      try {
        rmSync(srcPath);
      } catch {
        /* 保留 outbox 源文件不影响发布 */
      }
    }
  } catch (e) {
    fail(`写入失败：${e && e.message}`);
    return;
  }
  appendLog(
    `REVIEW-PUBLISH sid=${sid} kind=${kind} task=${basename(base)} out=${outRel} conclusion=${conclusion || 'n/a'}`
  );
  console.log(
    `review-publish: OK path=${outRel} kind=${kind} conclusion=${conclusion || 'n/a'} session_id=${sid}`
  );
  // 无人看管口径：结论为打回 / 有条件通过时不写待确认标记，编码侧按 skill 自动修 P0 / P1 后复审。
  // 受控单向恢复：本次发布后 outbox 已无待发布的 .md → 自动把角色从 review 恢复为 coding，
  // 主会话可继续修 P1 / 收尾；outbox 仍有待发布文件时保持 review，避免第二份产物被角色检查拒掉。
  let remaining = 0;
  try {
    remaining = readdirSync(OUTBOX_DIR).filter((f) => f.endsWith('.md')).length;
  } catch {
    remaining = 0;
  }
  if (remaining === 0 && setRole(sid, 'coding')) {
    appendLog(`ROLE-AUTO-RESTORE sid=${sid} role=review->coding reason=review-publish:${kind}`);
    console.log(`review-publish: 角色已自动恢复 coding（sid=${sid}）`);
  } else if (remaining > 0) {
    console.log(`review-publish: outbox 仍有 ${remaining} 份待发布文件，保持 review 角色`);
  }
}

try {
  main();
} catch (e) {
  fail(`异常：${e && e.message ? e.message : e}`);
}
