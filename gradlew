#!/usr/bin/env sh
set -eu
VERSION=8.7
BASE="${GRADLE_USER_HOME:-$HOME/.gradle}/wrapper/dists/gradle-${VERSION}-bin/automation-bootstrap"
EXE="$BASE/gradle-${VERSION}/bin/gradle"
if [ ! -x "$EXE" ]; then
  mkdir -p "$BASE"
  ZIP="${TMPDIR:-/tmp}/gradle-${VERSION}-bin.zip"
  curl -fL "https://services.gradle.org/distributions/gradle-${VERSION}-bin.zip" -o "$ZIP"
  unzip -oq "$ZIP" -d "$BASE"
fi
exec "$EXE" "$@"
