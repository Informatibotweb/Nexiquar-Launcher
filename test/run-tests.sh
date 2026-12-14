#!/bin/bash
# Test JVM del core launcher (niente Android): compila core + test e li esegue.
# Uso: ./test/run-tests.sh [path-release-json-reale]
set -e
cd "$(dirname "$0")/.."
export JAVA_HOME=$HOME/tools/jdk17
export PATH=$JAVA_HOME/bin:$PATH
mkdir -p build/test-classes
javac -encoding UTF-8 -d build/test-classes \
  $(find src/app/nexiquar/launcher/core -name "*.java") \
  test/LauncherCoreTest.java
java -cp build/test-classes LauncherCoreTest "$@"
