#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")/../.."
rm -rf tests/parser/build
mkdir -p tests/parser/build
sources=(tests/parser/ParserTest.java)
if [ -f app/src/main/java/com/personal/rozplaytv/SiteParser.java ]; then
  sources+=(app/src/main/java/com/personal/rozplaytv/SiteParser.java)
fi
java -jar ../toolchain/ecj.jar -source 8 -target 8 -cp libs/jsoup.jar:tests/json.jar -d tests/parser/build "${sources[@]}"
java -cp tests/parser/build:libs/jsoup.jar:tests/json.jar ParserTest "$@"
