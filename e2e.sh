#!/bin/sh
# Manual end-to-end check. Opens and closes its own disposable windows and takes over the mouse for about two minutes.
# Usage: sh e2e.sh C:/some/empty/scratch/folder
cd "$(dirname "$0")" || exit 1
for phase in first second; do
  java --enable-native-access=ALL-UNNAMED -cp 'target/app/*;target/test-classes' appgrouper.EndToEnd $phase "$1"
done
