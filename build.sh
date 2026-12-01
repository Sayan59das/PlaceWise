#!/bin/sh
# Builds PlaceWise with the plain JDK tools (javac, jar, java). No Maven is needed. The same as build.bat,
# for Linux and macOS:
#
#   sh build.sh                                compile the program and make target/placewise.jar
#   sh build.sh test                           the same, then compile and run ALL the tests
#   sh build.sh test --tag concurrency         only the tests tagged "concurrency"
#   sh build.sh test StorageTest,MainTest      only these test classes
#
# Needs a JDK (Java 25 or newer) and Node.js 22.12 or newer for the React build.
set -e
cd "$(dirname "$0")"

# Build the separate React frontend before touching the existing Java build.
node scripts/build-web.mjs

# 1. Start from an empty target folder.
rm -rf target
mkdir -p target/classes

# 2. Compile the program with the Java 25 rules, then copy schema.sql and the web page next to the classes.
javac --release 25 -Xlint:all -encoding UTF-8 -d target/classes src/main/java/com/placewise/*.java
cp -R src/main/resources/. target/classes/
mkdir -p target/classes/web
cp -R frontend/dist/. target/classes/web/

# 3. Make the jar. Its manifest names the class that starts the program and the MySQL driver files in lib/.
printf 'Main-Class: com.placewise.Main\nClass-Path: lib/mysql-connector-j-26.10.0.jar lib/protobuf-java-4.36.1.jar\n' \
    > target/MANIFEST.MF
jar --create --file target/placewise.jar --manifest target/MANIFEST.MF -C target/classes .
mkdir -p target/lib
cp lib/*.jar target/lib/
echo "Built target/placewise.jar"

# 4. Compile the tests and run them (TestRunner is in src/test/java).
if [ "$1" = "test" ]; then
    shift
    mkdir -p target/test-classes
    javac --release 25 -Xlint:all -encoding UTF-8 -d target/test-classes -cp "target/classes:lib/*:lib/test/*" \
        src/test/java/com/placewise/*.java
    java -Xmx1g -XX:-OmitStackTraceInFastThrow -cp "target/test-classes:target/classes:lib/*:lib/test/*" \
        com.placewise.TestRunner "$@"
fi
echo "BUILD SUCCESS"
