@echo off
rem -------------------------------------------------------------------------------
rem  Gradle Wrapper start-up script (Windows)
rem
rem  This script ensures that a usable copy of gradle-wrapper.jar exists before
rem  launching the build.  If the jar is missing or appears truncated (less than
rem  10 kB), it is downloaded from the Gradle GitHub repository using
rem  PowerShell or bitsadmin.
rem
rem  The actual Gradle distribution is downloaded by the wrapper itself based on
rem  the distributionUrl specified in gradle/wrapper/gradle-wrapper.properties.
rem -------------------------------------------------------------------------------

setlocal

set APP_HOME=%~dp0
set WRAPPER_JAR=%APP_HOME%gradle\wrapper\gradle-wrapper.jar

rem Ensure gradle\wrapper directory exists
if not exist "%APP_HOME%gradle\wrapper" (
  mkdir "%APP_HOME%gradle\wrapper"
)

rem Check if the wrapper jar is missing or too small (<10 kB)
set DOWNLOAD_JAR=false
if not exist "%WRAPPER_JAR%" (
  set DOWNLOAD_JAR=true
) else (
  for %%A in ("%WRAPPER_JAR%") do if %%~zA LSS 10240 set DOWNLOAD_JAR=true
)

if %DOWNLOAD_JAR%==true (
  echo Downloading Gradle wrapper jar...
  set DOWNLOAD_URL=https://raw.githubusercontent.com/gradle/gradle/master/gradle/wrapper/gradle-wrapper.jar
  rem Try PowerShell first
  powershell -NoProfile -Command "try { Invoke-WebRequest -Uri '%DOWNLOAD_URL%' -OutFile '%WRAPPER_JAR%' -UseBasicParsing } catch { exit 1 }" >nul 2>nul
  if exist "%WRAPPER_JAR%" (
    goto wrapperReady
  )
  rem Fallback to bitsadmin if PowerShell failed
  bitsadmin /transfer gradleWrapperDownload /download /priority normal %DOWNLOAD_URL% %WRAPPER_JAR% >nul 2>nul
  if not exist "%WRAPPER_JAR%" (
    echo Failed to download gradle-wrapper.jar
    exit /b 1
  )
)

:wrapperReady

rem Determine Java command to use
set "JAVA_CMD=java"
if defined JAVA_HOME (
  if exist "%JAVA_HOME%\bin\java.exe" (
    set "JAVA_CMD=%JAVA_HOME%\bin\java.exe"
  )
)

rem Verify that Java is available
if /I "%JAVA_CMD%"=="java" (
  where /Q java
  if errorlevel 1 (
    echo ERROR: Java executable not found.  Please set JAVA_HOME or ensure 'java' is in your PATH.
    exit /b 1
  )
) else if not exist "%JAVA_CMD%" (
  echo ERROR: Java executable not found.  Please set JAVA_HOME or ensure 'java' is in your PATH.
  exit /b 1
)

rem Launch the Gradle wrapper
"%JAVA_CMD%" -Dorg.gradle.appname=gradlew -cp "%WRAPPER_JAR%" org.gradle.wrapper.GradleWrapperMain %*

endlocal
