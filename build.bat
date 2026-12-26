@echo off
rem Builds dist\Aislopclient.exe. Needs a JDK 21+, Visual Studio with C++, and Minecraft 1.21.11
rem installed (only for its LWJGL jars).
setlocal enabledelayedexpansion
cd /d "%~dp0"

if not exist "%JAVA_HOME%\bin\javac.exe" set "JAVA_HOME="
if defined JAVA_HOME "%JAVA_HOME%\bin\javac.exe" --release 21 -version >nul 2>nul || set "JAVA_HOME="
if not defined JAVA_HOME for %%R in ("%LOCALAPPDATA%\Programs\Eclipse Adoptium" "%ProgramFiles%\Eclipse Adoptium" "%ProgramFiles%\Java" "%ProgramFiles%\Microsoft") do (
    if exist %%R for /d %%J in ("%%~R\jdk*") do "%%J\bin\javac.exe" --release 21 -version >nul 2>nul && set "JAVA_HOME=%%J"
)
if not defined JAVA_HOME echo No JDK 21 or newer found. Set JAVA_HOME.& exit /b 1

set "VSWHERE=%ProgramFiles(x86)%\Microsoft Visual Studio\Installer\vswhere.exe"
for /f "usebackq delims=" %%V in (`"%VSWHERE%" -latest -products * -requires Microsoft.VisualStudio.Component.VC.Tools.x86.x64 -property installationPath`) do set "VS=%%V"
if not defined VS echo Visual Studio with the C++ workload was not found.& exit /b 1

set "LWJGL=%APPDATA%\.minecraft\libraries\org\lwjgl"
set "CP="
for %%M in (lwjgl lwjgl-glfw lwjgl-opengl lwjgl-stb) do (
    if not exist "%LWJGL%\%%M\3.3.3\%%M-3.3.3.jar" echo Missing %%M 3.3.3 - launch Minecraft 1.21.11 once first.& exit /b 1
    set "CP=!CP!%LWJGL%\%%M\3.3.3\%%M-3.3.3.jar;"
)

if exist build rmdir /s /q build
mkdir build\classes
if not exist dist mkdir dist

echo [1/3] client.jar
dir /s /b java\*.java > build\sources.txt
rem javac argument files treat backslashes as escapes and split on spaces.
(for /f "usebackq delims=" %%F in ("build\sources.txt") do @set "F=%%F"& echo "!F:\=/!") > build\sources.arg
"%JAVA_HOME%\bin\javac.exe" --release 21 -encoding UTF-8 -Xlint:all -cp "%CP%" -d build\classes @build\sources.arg || exit /b 1
xcopy /q /i /y java\aislop\client\fonts build\classes\aislop\client\fonts >nul || exit /b 1
"%JAVA_HOME%\bin\jar.exe" --create --file build\client.jar -C build\classes . || exit /b 1

set "PATH=%PATH%;%ProgramFiles(x86)%\Microsoft Visual Studio\Installer"
call "%VS%\VC\Auxiliary\Build\vcvars64.bat" >nul || exit /b 1
set "FLAGS=/nologo /O2 /MT /utf-8 /DUNICODE /D_UNICODE /DNOMINMAX /DWIN32_LEAN_AND_MEAN /Fobuild\"

echo [2/3] aislopclient.dll
cl %FLAGS% /W3 /c third_party\minhook\src\*.c third_party\minhook\src\hde\hde64.c /Ithird_party\minhook\include || exit /b 1
cl %FLAGS% /W4 /std:c++20 /EHsc /LD bootstrap\bootstrap.cpp build\buffer.obj build\hook.obj build\trampoline.obj build\hde64.obj ^
   /Ithird_party\minhook\include /I"%JAVA_HOME%\include" /I"%JAVA_HOME%\include\win32" ^
   /Fe:build\aislopclient.dll /link user32.lib || exit /b 1

echo [3/3] Aislopclient.exe
rc /nologo /i build /fo build\injector.res injector\injector.rc || exit /b 1
cl %FLAGS% /W4 /std:c++20 /EHsc injector\injector.cpp build\injector.res /Fe:dist\Aislopclient.exe /link user32.lib || exit /b 1

rem The intermediate files contain full paths, and with them the Windows user name.
rmdir /s /q build

echo.
echo Built %~dp0dist\Aislopclient.exe
