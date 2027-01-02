#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."

if [[ $(uname -s) != Darwin ]]; then
    echo 'Local installation requires macOS. Use ./gradlew :composeApp:run instead.' >&2
    exit 1
fi
name='LifeUp Desktop.app'
target="/Applications/$name"
source_app="composeApp/build/compose/binaries/main/app/$name"
JAVA_HOME=$(/usr/libexec/java_home -v 17)
export JAVA_HOME
./gradlew packageDistributionForCurrentOS --stacktrace
lipo -verify_arch "$(uname -m)" "$source_app/Contents/runtime/Contents/Home/lib/server/libjvm.dylib"

# Stage beside the destination so a partial copy never replaces a working app.
stage=$(mktemp -d /Applications/.lifeup-install.XXXXXXXX)
trap 'rm -rf "$stage"' EXIT
ditto "$source_app" "$stage/$name"
if pgrep -f "^/Applications/LifeUp Desktop[.]app/Contents/MacOS/LifeUp Desktop( |$)" >/dev/null; then
    echo 'Quit the installed LifeUp Desktop after saving your work, then run again.' >&2
    exit 1
fi
if [[ -e $target ]]; then
    backup=$(mktemp -d "$HOME/Library/Application Support/LifeUp-previous.XXXXXXXX")
    mv "$target" "$backup/$name"
    echo "Previous installation: $backup/$name"
fi
if ! mv "$stage/$name" "$target"; then
    if [[ -n ${backup:-} ]]; then mv "$backup/$name" "$target"; fi
    exit 1
fi
open -n "$target"
