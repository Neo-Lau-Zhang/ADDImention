@echo off
chcp 65001 >nul
setlocal
rem Build adddi with a local Gradle 9.8.2 + JDK 25/21.
cd /d "%~dp0"
if "%JAVA_HOME%"=="" set "JAVA_HOME=C:\Users\Lilli\.jdks\openjdk-25.0.1"
set "GRADLE=D:\Documents\deepseek-harness\default-workspace\adddi\tools\gradle-9.8.2\bin\gradle.bat"
if not exist "%GRADLE%" (
    echo [adddi] 未找到本地 Gradle: %GRADLE%
    echo [adddi] 请改用 IDEA 打开本目录直接构建，或安装 Gradle 9.8.2 后执行 gradle build
    pause
    exit /b 1
)
call "%GRADLE%" build --no-daemon
echo.
echo [adddi] 产物目录: %~dp0build\libs
pause