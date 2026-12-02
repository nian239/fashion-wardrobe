@echo off
setlocal enableextensions enabledelayedexpansion

set "MAVEN_JDK="
if defined JAVA17_HOME if exist "%JAVA17_HOME%\bin\javac.exe" set "MAVEN_JDK=%JAVA17_HOME%"

if not defined MAVEN_JDK if defined JAVA_HOME if exist "%JAVA_HOME%\bin\javac.exe" (
  set "JAVA_VERSION="
  set "JAVA_MAJOR=0"
  for /f "usebackq tokens=2 delims==" %%v in (`findstr /b "JAVA_VERSION=" "%JAVA_HOME%\release"`) do set "JAVA_VERSION=%%~v"
  for /f "tokens=1 delims=." %%m in ("!JAVA_VERSION!") do set "JAVA_MAJOR=%%m"
  if !JAVA_MAJOR! GEQ 17 set "MAVEN_JDK=%JAVA_HOME%"
)

if not defined MAVEN_JDK (
  for /d %%d in ("E:\code\.toolchain\jdk-17.*") do if exist "%%~fd\bin\javac.exe" set "MAVEN_JDK=%%~fd"
)

if not defined MAVEN_JDK (
  echo [ERROR] JDK 17 or newer is required. Set JAVA_HOME or JAVA17_HOME to a JDK 17 installation. 1>&2
  exit /b 1
)

set "JAVA_HOME=%MAVEN_JDK%"
set "PATH=%JAVA_HOME%\bin;%PATH%"

if defined MAVEN_HOME (
  call "%MAVEN_HOME%\bin\mvn.cmd" %*
) else (
  call mvn %*
)
exit /b %ERRORLEVEL%
