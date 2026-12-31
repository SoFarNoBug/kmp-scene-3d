#!/bin/sh
# 编码闸 hook 启动器（POSIX sh）
# 用途：IDE 从 zsh 启动 hook 时 PATH 往往没有 Homebrew node，直接写 `node ...` 会 exit 127 且被当作非阻塞错误静默放行。
# 本脚本只负责找到可用的 node 并 exec；stdout 留给被调脚本输出 JSON，错误只走 stderr/日志。
#
# 解析顺序：
#   1) PATH 中的 node
#   2) /opt/homebrew/bin/node、/usr/local/bin/node
#   3) $CODEBUDDY_NODE_BIN（必须 ELECTRON_RUN_AS_NODE=1；裸调是 Electron 应用，会弹错并挂起）
#   4) ~/.volta / nvm / ~/.local / asdf 常见路径
set -u

if NODE="$(command -v node 2>/dev/null)" && [ -n "$NODE" ] && [ -x "$NODE" ]; then
  exec "$NODE" "$@"
fi

for candidate in /opt/homebrew/bin/node /usr/local/bin/node; do
  if [ -x "$candidate" ]; then
    exec "$candidate" "$@"
  fi
done

if [ -n "${CODEBUDDY_NODE_BIN:-}" ] && [ -x "$CODEBUDDY_NODE_BIN" ]; then
  export ELECTRON_RUN_AS_NODE=1
  exec "$CODEBUDDY_NODE_BIN" "$@"
fi

for candidate in "$HOME/.volta/bin/node" "$HOME"/.nvm/versions/node/*/bin/node \
                 "$HOME/.local/bin/node" "$HOME/.asdf/shims/node"; do
  if [ -n "$candidate" ] && [ -x "$candidate" ]; then
    exec "$candidate" "$@"
  fi
done

echo "coding-gate: node executable not found (PATH=$PATH)" >&2
ERR_LOG="${TMPDIR:-/tmp}/codebuddy-gate-hook-error.log"
printf '%s node-not-found PATH=%s\n' "$(date -u +%Y-%m-%dT%H:%M:%SZ)" "$PATH" >> "$ERR_LOG" 2>/dev/null || true
exit 1
