#!/usr/bin/env bash
set -uo pipefail
export PATH="/mingw64/bin:/usr/bin:/bin:$PATH"

BASE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$BASE"
LOG="$BASE/push-cached.log"
: > "$LOG"
log() { echo "$1" | tee -a "$LOG"; }

log "[1/3] 从 Windows 凭据管理器读取 GitHub 令牌..."
TOKEN=$(printf "protocol=https\nhost=github.com\n\n" | git credential fill 2>/dev/null | grep -i '^password=' | head -1 | sed 's/^password=//')
if [ -z "$TOKEN" ]; then
  log "ERROR: 凭据管理器无可用令牌。"
  exit 2
fi
log "令牌已读取（长度 ${#TOKEN}）。"

REMOTE="https://x-access-token:${TOKEN}@github.com/baiwuyu0824/fanyi-apk.git"
log "[2/3] 推送..."
if git push "$REMOTE" HEAD:main >>"$LOG" 2>&1; then
  log "[3/3] 推送成功，GitHub Actions 已触发编译。"
else
  log "ERROR: 推送失败，详见 push-cached.log。"
  exit 1
fi
