#!/usr/bin/env bash
#
# QA gate: unit tests, lint and release build, then checks on the release APK.
#
#   ./scripts/qa-gate.sh                         build, then check the APK
#   ./scripts/qa-gate.sh --skip-build <apk-path> only check an existing APK
#
# Needs ANDROID_HOME or ANDROID_SDK_ROOT.
set -euo pipefail

readonly MAX_APK_BYTES=4194304 # 4 MiB
readonly EXPECTED_PERMISSIONS='android.permission.ACCESS_NETWORK_STATE
android.permission.INTERNET'
# Dotted (strings), slashed (dex descriptors, entry paths).
readonly GMS_PATTERN='com[./]google[./](android[./]gms|firebase)'
# OkHttp compares the class name of a TLS socket with this prefix. It is only a
# string, not a GMS dependency, and the one exception to the pattern above.
readonly OKHTTP_PREFIX='com.google.android.gms.org.conscrypt.'

failures=0
pass() { printf 'PASS  %s\n' "$*"; }
fail() { printf 'FAIL  %s\n' "$*" >&2; failures=$((failures + 1)); }
die() { printf 'ERROR %s\n' "$*" >&2; exit 2; }
usage() { die 'usage: scripts/qa-gate.sh [--skip-build <apk-path>]'; }

repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"

# Newest stable build-tools that contain aapt2.
find_aapt2() {
    local sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}" version found=''
    [ -n "$sdk" ] || die 'set ANDROID_HOME or ANDROID_SDK_ROOT'
    [ -d "$sdk/build-tools" ] || die "no build-tools in $sdk"
    while IFS= read -r version; do
        if [ -x "$sdk/build-tools/$version/aapt2" ]; then
            found="$sdk/build-tools/$version/aapt2"
        fi
    done < <(find "$sdk/build-tools" -mindepth 1 -maxdepth 1 -exec basename {} \; |
        grep -E '^[0-9]+(\.[0-9]+)*$' | sort -V)
    [ -n "$found" ] || die "no aapt2 in $sdk/build-tools"
    printf '%s\n' "$found"
}

# The metadata names the APK of the last build, so an old signed or unsigned
# APK left in the folder is never checked by mistake.
find_built_apk() {
    local dir="$repo_root/app/build/outputs/apk/release" name
    [ -f "$dir/output-metadata.json" ] || die "no release build in $dir"
    name="$(sed -n 's/.*"outputFile"[[:space:]]*:[[:space:]]*"\([^"]*\)".*/\1/p' "$dir/output-metadata.json")"
    [ -n "$name" ] || die 'no outputFile in output-metadata.json'
    [ "$(wc -l <<<"$name")" -eq 1 ] || die 'expected one release APK, found several'
    printf '%s\n' "$dir/$name"
}

# Prints "<element> <attribute> <value>" for each android: attribute of the
# manifest tree on stdin.
manifest_attributes() {
    awk '
        $1 == "E:" { element = $2; next }
        $1 == "A:" && match($0, /android:[A-Za-z]+\(0x[0-9a-f]+\)=/) {
            attribute = substr($0, RSTART + 8, RLENGTH - 9)
            sub(/\(.*/, "", attribute)
            value = substr($0, RSTART + RLENGTH)
            if (value ~ /^"/) { sub(/^"/, "", value); sub(/".*/, "", value) }
            print element, attribute, value
        }'
}

apk=''
case "${1:-}" in
    '') ;;
    --skip-build)
        if [ "$#" -ne 2 ] || [ -z "$2" ]; then usage; fi
        apk="$2"
        ;;
    *) usage ;;
esac

aapt2="$(find_aapt2)"
command -v unzip >/dev/null || die 'unzip is not installed'

if [ -z "$apk" ]; then
    (cd "$repo_root" && ./gradlew testDebugUnitTest lintDebug assembleRelease)
    apk="$(find_built_apk)"
fi
[ -f "$apk" ] || die "no APK at $apk"

work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT

printf '\nChecking %s\n' "$apk"
"$aapt2" dump xmltree --file AndroidManifest.xml "$apk" >"$work/manifest.txt"
manifest_attributes <"$work/manifest.txt" >"$work/attributes.txt"
unzip -Z1 "$apk" >"$work/entries.txt"
unzip -p "$apk" >"$work/contents.bin"

has_attribute() { grep -Fxq -- "$1" "$work/attributes.txt"; }

# 1. Permissions, including uses-permission-sdk-23 and similar.
permissions="$(awk '$1 ~ /^uses-permission/ && $2 == "name" { print $3 }' "$work/attributes.txt" | LC_ALL=C sort)"
if [ "$permissions" = "$EXPECTED_PERMISSIONS" ]; then
    pass "permissions: $(paste -sd' ' - <<<"$permissions")"
else
    fail "permissions differ (< expected, > found):"
    diff <(printf '%s\n' "$EXPECTED_PERMISSIONS") <(printf '%s\n' "$permissions") >&2 || true
fi

# 2. No GMS or Firebase in the manifest, the entry names or their contents.
gms_hits="$(
    grep -E "$GMS_PATTERN" "$work/manifest.txt" | sed 's/^ */manifest: /' || true
    grep -E "$GMS_PATTERN" "$work/entries.txt" | sed 's/^/entry: /' || true
    LC_ALL=C grep -aoE "${GMS_PATTERN}[A-Za-z0-9_./\$]*" "$work/contents.bin" | sort -u |
        grep -Fxv -- "$OKHTTP_PREFIX" | sed 's/^/content: /' || true
)"
if [ -z "$gms_hits" ]; then
    pass "no GMS or Firebase references in the manifest or $(wc -l <"$work/entries.txt" | tr -d ' ') APK entries"
else
    fail 'GMS or Firebase references found:'
    printf '%s\n' "$gms_hits" >&2
fi

# 3. One APK for touch devices and TV boxes.
for category in LAUNCHER LEANBACK_LAUNCHER; do
    if has_attribute "category name android.intent.category.$category"; then
        pass "launcher category $category"
    else
        fail "launcher category $category is missing"
    fi
done

if grep -q '^application banner .' "$work/attributes.txt"; then
    pass 'application banner'
else
    fail 'application banner is missing'
fi

# "required" belongs to the uses-feature element whose name came before it.
touchscreen="$(awk '
    $1 == "uses-feature" && $2 == "name" { name = $3 }
    $1 == "uses-feature" && $2 == "required" && name == "android.hardware.touchscreen" { print $3 }
' "$work/attributes.txt")"
if [ "$touchscreen" = false ]; then
    pass 'android.hardware.touchscreen required=false'
else
    fail "android.hardware.touchscreen must be declared once with required=false (found: ${touchscreen:-none})"
fi

# 4. Size.
bytes="$(wc -c <"$apk" | tr -d ' ')"
size="$bytes bytes ($(LC_ALL=C awk -v b="$bytes" 'BEGIN { printf "%.2f", b / 1048576 }') MiB)"
if [ "$bytes" -le "$MAX_APK_BYTES" ]; then
    pass "APK size $size, limit $MAX_APK_BYTES"
else
    fail "APK size $size is over the limit of $MAX_APK_BYTES bytes"
fi

if [ "$failures" -gt 0 ]; then
    printf '\nQA gate FAILED: %d check(s)\n' "$failures" >&2
    exit 1
fi
printf '\nQA gate passed\n'
