@echo off
rem Windows entry for platform.sh: runs it in Git Bash with the same arguments and returns its exit code.
rem PowerShell or Command Prompt, from any folder:  infra\gcp\operations\platform.cmd status   (or: help)
setlocal
set "GIT_BASH="

rem Git Bash: next to the git on the PATH, then the installation Git for Windows records, then the usual folders.
rem Never C:\Windows\System32\bash.exe, which is WSL.
for /f "delims=" %%G in ('where git.exe 2^>nul') do call :from_git "%%~dpG"
for /f "tokens=2,*" %%A in ('reg query "HKLM\SOFTWARE\GitForWindows" /v InstallPath 2^>nul ^| find "InstallPath"') do call :try "%%B\bin\bash.exe"
for /f "tokens=2,*" %%A in ('reg query "HKCU\SOFTWARE\GitForWindows" /v InstallPath 2^>nul ^| find "InstallPath"') do call :try "%%B\bin\bash.exe"
call :try "%ProgramFiles%\Git\bin\bash.exe"
call :try "%LocalAppData%\Programs\Git\bin\bash.exe"

if not defined GIT_BASH (
  echo ERROR: Git Bash was not found. Install Git for Windows from https://git-scm.com/download/win, 1>&2
  echo then open a new PowerShell or Command Prompt and run this command again. 1>&2
  exit /b 1
)

rem Forward slashes, so that the script finds its own folder; quotes keep paths with spaces whole.
set "SCRIPT=%~dp0platform.sh"
set "KRONOS_COMMAND_NAME=infra\gcp\operations\platform.cmd"
"%GIT_BASH%" "%SCRIPT:\=/%" %*
exit /b %ERRORLEVEL%

:from_git
rem git.exe lives in cmd\, bin\ or mingw64\bin\ of the installation; bash.exe in bin\.
call :try "%~1..\bin\bash.exe"
call :try "%~1..\..\bin\bash.exe"
exit /b 0

:try
if defined GIT_BASH exit /b 0
if exist "%~1" set "GIT_BASH=%~f1"
exit /b 0
