@echo off
cd /d "%~dp0"
where java >nul 2>nul
if errorlevel 1 (
echo Install JDK 21 and reopen this launcher.
pause
exit /b 1
)
echo Starting PayLedger. Keep this window open. Press Ctrl+C to stop.
start "" /b powershell -NoProfile -Command "for($i=0;$i -lt 35;$i++){try{if((Invoke-WebRequest -UseBasicParsing http://127.0.0.1:8790/ -TimeoutSec 1).StatusCode -eq 200){Start-Process 'http://127.0.0.1:8790/';break}}catch{};Start-Sleep 1}"
java -cp "h2.jar;gson.jar" PayLedger.java
pause
