@echo off
cd /d "%~dp0"
where gh >nul 2>nul || (echo Install GitHub CLI first. & pause & exit /b 1)
where git >nul 2>nul || (echo Install Git first. & pause & exit /b 1)
gh auth status || gh auth login --web --git-protocol https || exit /b 1
for /f %%a in ('gh api user --jq .login') do set "ACCOUNT=%%a"
if /I not "%ACCOUNT%"=="ayush-h-pawar" (echo Switch to ayush-h-pawar and retry. & pause & exit /b 1)
gh auth setup-git || exit /b 1
git init -b main || exit /b 1
git add PayLedger.java web README.md DEPLOY.md benchmark.py results.txt test.py Dockerfile compose.yaml .dockerignore .gitignore Start.bat Publish.bat start.sh gson.jar h2.jar NOTICE.md docs || exit /b 1
git -c user.name="Ayush Pawar" -c user.email="241800606+ayush-h-pawar@users.noreply.github.com" commit -m "Build PayLedger payment operations workspace" || exit /b 1
gh repo create ayush-h-pawar/PayLedger --public --source=. --remote=origin --push
pause
