#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
kotlinc core/src/main/kotlin/family/tracker/core/*.kt core/src/test/kotlin/family/tracker/core/*.kt -include-runtime -d "$work/checks.jar"
java -jar "$work/checks.jar"
