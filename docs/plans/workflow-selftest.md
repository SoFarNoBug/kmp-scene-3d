# Plan: workflow-selftest

> 状态：自测用（2026-12-30）。验证 `.codebuddy` 编码 / 审查工作流能否端到端跑通；自测结束后删除源码占位与 changelog 条目，仅保留本 Plan 与审查报告作为样例。

## 目标

用一处最小、可逆、全 target 可编译的源码改动，走完「按计划行事」全链路：编译门 `run` 留戳 → `CHANGELOG.md` 追加 → 独立子 Agent 审查写 outbox → `review-publish.mjs` 发布 → Stop 门放行。

## 改动文件树

```text
kmp-scene-3d/src/commonMain/kotlin/com/jlj/kmp/scene3d/
└─ A  WorkflowSelfTest.kt     # internal object，仅一个 const val MARKER = "workflow-selftest"；自测后删除
CHANGELOG.md
└─ M  Unreleased / 0.5.0      # 追加一条 [TEST] workflow-selftest 占位条目；自测后回滚
docs/
├─ A  plans/workflow-selftest.md            # 本文件
└─ A  reviews/review-workflow-selftest.md   # 审核子 Agent 经 review-publish 发布
.codebuddy/
└─     hooks/.state/                         # 不改：运行态（baseline / verify / outbox）
```

不改动：`Renderer` / `Engine` / 任何既有源码、构建脚本、README / CONTEXT / ADR。

## 步骤

1. `role coding`；模拟用户消息「按计划行事」（mode=plan，整会话解锁）。
2. 新增占位源码文件；`CHANGELOG.md` 追加占位条目。
3. 编译门：`compile-verify-stamp.mjs run -- ./gradlew compileDebugKotlinAndroid compileKotlinJs compileKotlinIosArm64 compileKotlinIosSimulatorArm64 --console=plain`，要求 PASS；`check --session` 复核。
4. 派具备 Write + Bash 的独立子 Agent 执行 `kmp-scene-3d-code-review`（只读），报告写 `.codebuddy/hooks/.state/review-outbox/review-workflow-selftest.md`。
5. 主会话 `review-publish.mjs publish --task workflow-selftest` → `docs/reviews/review-workflow-selftest.md`。
6. 模拟 Stop hook → 期望放行。
7. 清理：删除占位源码、回滚 `CHANGELOG.md`、清理自测会话状态。

## 不做

- 不触碰任何业务逻辑；不提交 git。

## 完成标准

- `verify: PASS`（四 target 编译 exit 0，快照稳定）
- `docs/reviews/review-workflow-selftest.md` 存在且结论为「通过 / 有条件通过」
- Stop hook 返回 `continue: true`

## 风险与待拍板

- 全 target 编译首次可能较慢（iOS / JS 冷编译）；若某 target 因本机工具链失败，记录为编译门默认命令的环境约束。
