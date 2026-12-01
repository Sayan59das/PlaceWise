@echo off
rem Builds PlaceWise with the plain JDK tools (javac, jar, java). No Maven is needed.
rem
rem   build.bat                                compile the program and make target\placewise.jar
rem   build.bat test                           the same, then compile and run ALL the tests
rem   build.bat test --tag concurrency         only the tests tagged "concurrency"
rem   build.bat test StorageTest,MainTest      only these test classes
rem
rem lib\       the MySQL driver the program needs when it runs with a database
rem lib\test\  JUnit, AssertJ and H2, needed only by the tests
rem
rem Needs a JDK (Java 25 or newer) and Node.js 22.12 or newer for the React build.

setlocal
cd /d "%~dp0"

rem Build the separate React frontend first; a failed frontend build leaves the current jar intact.
node scripts\build-web.mjs
if errorlevel 1 goto failed

rem 1. Start from an empty target folder.
if exist target rmdir /s /q target
if exist target goto locked
mkdir target\classes

rem 2. Compile the program with the Java 25 rules, then copy schema.sql and the web page next to the classes.
javac --release 25 -Xlint:all -encoding UTF-8 -d target\classes src\main\java\com\placewise\*.java
if errorlevel 1 goto failed
xcopy /e /i /q /y src\main\resources target\classes >nul
if errorlevel 1 goto failed
xcopy /e /i /q /y frontend\dist target\classes\web >nul
if errorlevel 1 goto failed

rem 3. Make the jar. Its manifest names the class that starts the program and the MySQL driver files in lib\.
rem    The jar tool sits in the JDK's bin folder, which is not always on the PATH, so ask java where the JDK is.
for /f "tokens=2 delims==" %%h in ('java -XshowSettings:properties -version 2^>^&1 ^| findstr /l /c:"java.home"') do set "JDK_HOME=%%h"
set "JDK_HOME=%JDK_HOME:~1%"
(
    echo Main-Class: com.placewise.Main
    echo Class-Path: lib/mysql-connector-j-26.10.0.jar lib/protobuf-java-4.36.1.jar
) > target\MANIFEST.MF
"%JDK_HOME%\bin\jar" --create --file target\placewise.jar --manifest target\MANIFEST.MF -C target\classes .
if errorlevel 1 goto failed
mkdir target\lib
copy /y lib\*.jar target\lib >nul
echo Built target\placewise.jar

if /i not "%1"=="test" goto success

rem 4. Compile the tests and run them (TestRunner is in src\test\java).
mkdir target\test-classes
javac --release 25 -Xlint:all -encoding UTF-8 -d target\test-classes -cp "target\classes;lib\*;lib\test\*" src\test\java\com\placewise\*.java
if errorlevel 1 goto failed
java -Xmx1g -XX:-OmitStackTraceInFastThrow -cp "target\test-classes;target\classes;lib\*;lib\test\*" com.placewise.TestRunner %2 %3 %4 %5 %6 %7 %8 %9
if errorlevel 1 goto failed

:success
echo BUILD SUCCESS
exit /b 0

:locked
echo The target folder could not be deleted. Is PlaceWise still running? Stop it and try again.

:failed
echo BUILD FAILED
exit /b 1
