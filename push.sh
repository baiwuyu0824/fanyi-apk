#!/usr/bin/env bash
set -uo pipefail

export PATH="/mingw64/bin:/usr/bin:/bin:$PATH"

BASE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$BASE"
LOG="$BASE/push.log"
TOKEN_FILE="$BASE/token.txt"

: > "$LOG"
log() { echo "$1" | tee -a "$LOG"; }

log "[0/4] 读取令牌文件..."
if [ ! -f "$TOKEN_FILE" ]; then
  log "ERROR: 未找到 token.txt。请把令牌粘贴进 token.txt 并保存后重新运行。"
  exit 1
fi
TOKEN=$(tr -d '\r\n \t' < "$TOKEN_FILE")
if [ -z "$TOKEN" ]; then
  log "ERROR: token.txt 是空的。"
  exit 1
fi
log "令牌已读取（长度 ${#TOKEN}）。"

REMOTE="https://x-access-token:${TOKEN}@github.com/baiwuyu0824/fanyi-apk.git"

log "[1/4] 检查远程仓库状态..."
if git ls-remote --exit-code "$REMOTE" HEAD >>"$LOG" 2>&1; then
  log "远程仓库非空，先拉取远程 main 合并，避免覆盖已有内容..."
  git fetch "$REMOTE" "+refs/heads/main:refs/remotes/origin/main" >>"$LOG" 2>&1 || true
  if git rev-parse --verify -q refs/remotes/origin/main >/dev/null; then
    git merge --allow-unrelated-histories -m "merge remote main" refs/remotes/origin/main >>"$LOG" 2>&1 || {
      log "ERROR: 合并出现冲突，请把 push.log 内容发给助手处理，不要强制推送。"
      exit 1
    }
  fi
else
  log "远程仓库为空，直接推送。"
fi

log "[2/4] 推送 master -> main..."
if git push "$REMOTE" HEAD:main >>"$LOG" 2>&1; then
  log "[3/4] 推送成功。"
  log "[4/4] GitHub Actions 已自动触发编译。"
  log "编译进度: https://github.com/baiwuyu0824/fanyi-apk/actions"
  log "APK 下载: 该次 Run 页面底部 Artifacts -> realtime-subtitle-debug"
else
  log "ERROR: 推送失败，请把 push.log 内容发给助手处理。"
  exit 1
fi

rm -f "$TOKEN_FILE"
log "令牌文件 token.txt 已自动删除。"
