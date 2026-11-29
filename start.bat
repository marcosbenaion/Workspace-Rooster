@echo off
setlocal

set "ROOT_DIR=%~dp0"

echo Starting Spring Boot backend on http://localhost:8080 in a new window...
start "Workspace Roster Backend" /D "%ROOT_DIR%backend" cmd /k mvnw.cmd spring-boot:run

pushd "%ROOT_DIR%frontend"
if not exist "node_modules" (
    echo Installing frontend dependencies...
    call npm install
    if errorlevel 1 (
        echo Failed to install frontend dependencies.
        popd
        exit /b 1
    )
)

echo Waiting for backend at http://localhost:8080/api/health...
powershell -NoProfile -Command "$url = 'http://localhost:8080/api/health'; while ($true) { try { $r = Invoke-WebRequest -UseBasicParsing -Uri $url -TimeoutSec 2; if ($r.StatusCode -eq 200) { break } } catch {}; Start-Sleep -Seconds 1 }"
if errorlevel 1 (
    popd
    exit /b 1
)

echo Backend is ready. Starting Angular frontend on http://localhost:4200...
call npx ng serve --open
popd
endlocal
