@echo off
chcp 65001 >nul
title Push RealtimeSubtitle to GitHub
echo.
echo ================================================
echo   Push RealtimeSubtitle to GitHub
echo ================================================
echo.
echo A Notepad window will open with token.txt.
echo Paste your GitHub token into it, save, and CLOSE Notepad.
echo (Only the token, no extra text.)
echo.
if not exist token.txt type nul > token.txt
notepad token.txt
echo.
echo Press any key to push after saving the token...
pause
"D:\WorkBuddy\versions\5.12.2\resources\vendor\PortableGit\usr\bin\bash.exe" -lc "cd /c/Users/PC/WorkBuddy/2026-12-02-18-02-58/RealtimeSubtitle && bash push.sh"
echo.
echo Done. Details were saved to push.log in this folder.
pause
