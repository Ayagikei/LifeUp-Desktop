#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")/.."

if [[ $(uname -s) != Darwin ]]; then
    echo "macOS signing and notarization require macOS." >&2
    exit 1
fi

APP_PATH="${1:-composeApp/build/compose/binaries/main/app/LifeUp Desktop.app}"
DMG_OUT="${2:-}"
ENTITLEMENTS="$(pwd)/composeApp/entitlements.plist"
VOL_NAME="LifeUp Desktop"

if [[ ! -d "$APP_PATH" ]]; then
    echo "App bundle not found: $APP_PATH" >&2
    exit 1
fi
if [[ ! -f "$ENTITLEMENTS" ]]; then
    echo "Entitlements file not found: $ENTITLEMENTS" >&2
    exit 1
fi
APP_PATH="$(cd "$APP_PATH" && pwd)"

VERSION=$(/usr/libexec/PlistBuddy -c "Print :CFBundleShortVersionString" "$APP_PATH/Contents/Info.plist")
RAW_ARCH=$(uname -m)
case "$RAW_ARCH" in
    arm64) ARCH="arm64" ;;
    x86_64) ARCH="x64" ;;
    *) ARCH="$RAW_ARCH" ;;
esac
if [[ -z "$DMG_OUT" ]]; then
    DMG_OUT="$(pwd)/composeApp/build/compose/binaries/main/dmg/LifeUp-Desktop-${VERSION}-macos-${ARCH}.dmg"
fi
mkdir -p "$(dirname "$DMG_OUT")"
DMG_OUT="$(cd "$(dirname "$DMG_OUT")" && pwd)/$(basename "$DMG_OUT")"

KEYCHAIN_ARGS=()
FIND_KEYCHAIN_ARGS=()
if [[ -n "${MACOS_KEYCHAIN:-}" ]]; then
    KEYCHAIN_ARGS=(--keychain "$MACOS_KEYCHAIN")
    FIND_KEYCHAIN_ARGS=("$MACOS_KEYCHAIN")
fi

IDENTITY="${MACOS_SIGNING_IDENTITY:-}"
if [[ -z "$IDENTITY" ]]; then
    IDENTITIES=()
    while IFS= read -r line; do
        [[ -n "$line" ]] && IDENTITIES+=("$line")
    done < <(security find-identity -v -p codesigning ${FIND_KEYCHAIN_ARGS[@]+"${FIND_KEYCHAIN_ARGS[@]}"} | sed -n 's/.*"\(Developer ID Application:[^"]*\)".*/\1/p')
    if [[ ${#IDENTITIES[@]} -eq 1 ]]; then
        IDENTITY="${IDENTITIES[0]}"
    else
        echo "Set MACOS_SIGNING_IDENTITY (found ${#IDENTITIES[@]} Developer ID Application identities)." >&2
        exit 1
    fi
fi

echo "Signing with identity: $IDENTITY"
echo "Target app: $APP_PATH"
echo "Output DMG: $DMG_OUT"

TMP_ROOT=$(mktemp -d "${TMPDIR:-/tmp}/lifeup-sign.XXXXXXXX")
trap 'rm -rf "$TMP_ROOT"' EXIT

sign_macho() {
    local target="$1"
    codesign --force --options runtime --timestamp \
        --entitlements "$ENTITLEMENTS" \
        ${KEYCHAIN_ARGS[@]+"${KEYCHAIN_ARGS[@]}"} \
        --sign "$IDENTITY" \
        "$target"
}

is_macho() {
    file -b "$1" 2>/dev/null | grep -q "Mach-O"
}

# 1. Sign any Mach-O native binaries packaged inside JARs under Contents/app (e.g., Skiko dylibs).
if [[ -d "$APP_PATH/Contents/app" ]]; then
    while IFS= read -r -d '' jar; do
        jar_work="$TMP_ROOT/jar-$(basename "$jar").d"
        mkdir -p "$jar_work"
        (
            cd "$jar_work"
            unzip -q "$jar"
            signed_any=0
            while IFS= read -r -d '' lib; do
                if is_macho "$lib"; then
                    echo "Signing embedded JAR binary: $(basename "$jar")::$lib"
                    sign_macho "$lib"
                    signed_any=1
                fi
            done < <(find . -type f \( -name '*.dylib' -o -name '*.jnilib' -o -name '*.so' \) -print0)
            if [[ $signed_any -eq 1 ]]; then
                repacked="$TMP_ROOT/repacked-$(basename "$jar")"
                zip -q -r "$repacked" .
                mv "$repacked" "$jar"
            fi
        )
        rm -rf "$jar_work"
    done < <(find "$APP_PATH/Contents/app" -type f -name '*.jar' -print0)
fi

# 2. Sign nested binaries inside Contents/app, Contents/runtime and Contents/Frameworks (deepest first).
for root_dir in "$APP_PATH/Contents/app" "$APP_PATH/Contents/runtime" "$APP_PATH/Contents/Frameworks"; do
    [[ -d "$root_dir" ]] || continue
    while IFS= read -r -d '' item; do
        if is_macho "$item"; then
            sign_macho "$item"
        fi
    done < <(find "$root_dir" -depth -type f \( -name '*.dylib' -o -name '*.jnilib' -o -name '*.so' -o -perm -111 \) -print0)
    while IFS= read -r -d '' bundle; do
        codesign --force --options runtime --timestamp ${KEYCHAIN_ARGS[@]+"${KEYCHAIN_ARGS[@]}"} --sign "$IDENTITY" "$bundle"
    done < <(find "$root_dir" -depth -type d \( -name '*.framework' -o -name '*.bundle' -o -name '*.app' \) -print0)
done

# 3. Sign any standalone executables in Contents/MacOS and finally the outer .app bundle.
if [[ -d "$APP_PATH/Contents/MacOS" ]]; then
    while IFS= read -r -d '' exe; do
        if is_macho "$exe"; then
            sign_macho "$exe"
        fi
    done < <(find "$APP_PATH/Contents/MacOS" -type f -print0)
fi

sign_macho "$APP_PATH"
echo "Verifying .app signature..."
codesign --verify --deep --strict --verbose=2 "$APP_PATH"

# 4. Build and sign DMG.
STAGE_DMG="$TMP_ROOT/dmg-stage"
mkdir -p "$STAGE_DMG"
ditto "$APP_PATH" "$STAGE_DMG/$(basename "$APP_PATH")"
ln -s /Applications "$STAGE_DMG/Applications"
rm -f "$DMG_OUT"
hdiutil create -volname "$VOL_NAME" -srcfolder "$STAGE_DMG" -ov -format UDZO "$DMG_OUT"
codesign --force --timestamp ${KEYCHAIN_ARGS[@]+"${KEYCHAIN_ARGS[@]}"} --sign "$IDENTITY" "$DMG_OUT"

# 5. Submit for Apple Notarization.
# Prefer native xcrun notarytool when ASC API key env vars are provided (zero extra CLI deps in CI).
echo "Submitting DMG for Apple notarization..."
if [[ -n "${ASC_KEY_ID:-}" && -n "${ASC_ISSUER_ID:-}" && ( -n "${ASC_KEY_PATH:-}" || -n "${ASC_PRIVATE_KEY:-}" ) ]]; then
    KEY_FILE="${ASC_KEY_PATH:-}"
    if [[ -z "$KEY_FILE" ]]; then
        KEY_FILE="$TMP_ROOT/AuthKey_${ASC_KEY_ID}.p8"
        (umask 077 && printf '%s\n' "$ASC_PRIVATE_KEY" > "$KEY_FILE")
    fi
    SUBMIT_JSON=$(xcrun notarytool submit "$DMG_OUT" \
        --key "$KEY_FILE" \
        --key-id "$ASC_KEY_ID" \
        --issuer "$ASC_ISSUER_ID" \
        --wait \
        --output-format json)
    echo "$SUBMIT_JSON"
    SUB_STATUS=$(printf '%s' "$SUBMIT_JSON" | python3 -c "import sys,json; print(json.load(sys.stdin).get('status',''))")
    SUB_ID=$(printf '%s' "$SUBMIT_JSON" | python3 -c "import sys,json; print(json.load(sys.stdin).get('id',''))")
    if [[ "$SUB_STATUS" != "Accepted" ]]; then
        echo "Notarization failed with status: $SUB_STATUS (id: $SUB_ID)" >&2
        if [[ -n "$SUB_ID" ]]; then
            xcrun notarytool log "$SUB_ID" \
                --key "$KEY_FILE" \
                --key-id "$ASC_KEY_ID" \
                --issuer "$ASC_ISSUER_ID" >&2 || true
        fi
        exit 1
    fi
elif command -v asc >/dev/null 2>&1; then
    SUBMIT_JSON=$(asc notarization submit --file "$DMG_OUT" --wait --output json)
    echo "$SUBMIT_JSON"
    SUB_STATUS=$(printf '%s' "$SUBMIT_JSON" | python3 -c "import sys,json; d=json.load(sys.stdin); print(d.get('data',{}).get('attributes',{}).get('status','') or d.get('status',''))")
    SUB_ID=$(printf '%s' "$SUBMIT_JSON" | python3 -c "import sys,json; d=json.load(sys.stdin); print(d.get('data',{}).get('id','') or d.get('id',''))")
    if [[ "$SUB_STATUS" != "Accepted" ]]; then
        echo "Notarization failed with status: $SUB_STATUS (id: $SUB_ID)" >&2
        if [[ -n "$SUB_ID" ]]; then
            asc notarization log --id "$SUB_ID" >&2 || true
        fi
        exit 1
    fi
else
    echo "Provide ASC_KEY_ID/ASC_ISSUER_ID/(ASC_KEY_PATH or ASC_PRIVATE_KEY) or install asc CLI." >&2
    exit 1
fi

# 6. Staple and validate Gatekeeper assessment.
echo "Stapling notarization ticket..."
xcrun stapler staple "$DMG_OUT"
xcrun stapler validate "$DMG_OUT"
spctl -a -vvv -t open --context context:primary-signature "$DMG_OUT"

echo "Done! Notarized DMG: $DMG_OUT"
shasum -a 256 "$DMG_OUT"
