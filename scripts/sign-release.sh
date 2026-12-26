#!/usr/bin/env bash
# Signs the unsigned release APK of a draft release on your computer, so that
# the release key never leaves it, and checks the result as IzzyOnDroid will.
#
#   1. checks the unsigned APK is the one the release workflow built (--expect,
#      the "unsigned-sha256" of the draft's notes);
#   2. signs it with apksigner without re-aligning it (--alignment-preserved
#      true): the signed APK is then that exact file plus the signature, which
#      is what IzzyOnDroid's rebuild can reproduce. APK Signature Scheme v2 and
#      v3 only (minSdk 24 needs no v1 signature);
#   3. verifies the signature, and that the certificate is the app's
#      (scripts/release-certificate.sha256): every version must be signed with
#      the same key, or Android refuses the update;
#   4. if apksigcopier is installed, copies the signature onto the unsigned
#      APK and checks that this gives the signed APK byte for byte, as
#      IzzyOnDroid's verifier does. Optional: verify-release.yml does the same
#      check on GitHub Actions once the release is published (with rbtlog, as
#      in FFmpegGUI); here it only catches a problem before publishing;
#   5. writes SHA256SUMS (the signed APK and, if given, the source archive).
#
# Usage:
#   scripts/sign-release.sh --ks KEYSTORE [--ks-key-alias ALIAS] [--expect SHA256] \
#       wifi-audio-streaming-android-v<version>-unsigned.apk \
#       [wifi-audio-streaming-android-v<version>-source.tar.xz]
#
# Writes wifi-audio-streaming-android-v<version>.apk and SHA256SUMS next to the
# unsigned APK. Needs apksigner (Android SDK build-tools; set APKSIGNER, or have
# it on PATH, or ANDROID_HOME set); apksigcopier is optional (step 4).
# apksigner asks for the keystore password.

set -euo pipefail
export LC_ALL=C

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
CERT_FILE="$ROOT/scripts/release-certificate.sha256"
NAME=wifi-audio-streaming-android

die() { echo "error: $*" >&2; exit 1; }
info() { echo "==> $*"; }

KS="" ALIAS="" EXPECT="" ARGS=()
while [[ $# -gt 0 ]]; do
    case "$1" in
        --ks) KS="${2:-}"; shift 2 ;;
        --ks-key-alias) ALIAS="${2:-}"; shift 2 ;;
        --expect) EXPECT="${2:-}"; shift 2 ;;
        -h|--help) sed -n '2,28p' "${BASH_SOURCE[0]}"; exit 0 ;;
        --*) die "unknown option $1" ;;
        *) ARGS+=("$1"); shift ;;
    esac
done
[[ ${#ARGS[@]} -ge 1 && ${#ARGS[@]} -le 2 ]] || die "give the unsigned APK, and optionally the source archive (--help)"
[[ -n "$KS" && -f "$KS" ]] || die "give the keystore with --ks"
UNSIGNED="${ARGS[0]}"
SOURCE="${ARGS[1]:-}"
[[ -f "$UNSIGNED" ]] || die "$UNSIGNED: no such file"
[[ -z "$SOURCE" || -f "$SOURCE" ]] || die "$SOURCE: no such file"

base="$(basename "$UNSIGNED")"
[[ "$base" =~ ^${NAME}-(v[0-9]+\.[0-9]+\.[0-9]+)-unsigned\.apk$ ]] \
    || die "$base is not named $NAME-v<version>-unsigned.apk"
TAG="${BASH_REMATCH[1]}"
DIR="$(cd "$(dirname "$UNSIGNED")" && pwd)"
SIGNED="$DIR/$NAME-$TAG.apk"
if [[ -n "$SOURCE" ]]; then
    [[ "$(basename "$SOURCE")" == "$NAME-$TAG-source.tar.xz" ]] || die "the source archive of $TAG is named $NAME-$TAG-source.tar.xz"
    [[ "$(cd "$(dirname "$SOURCE")" && pwd)" == "$DIR" ]] || die "put the source archive in the folder of the unsigned APK"
fi
[[ ! -e "$SIGNED" ]] || die "$SIGNED already exists: move it away first"

# apksigner: $APKSIGNER, then PATH, then the newest build-tools of the SDK.
if [[ -z "${APKSIGNER:-}" ]]; then
    if command -v apksigner >/dev/null 2>&1; then
        APKSIGNER="$(command -v apksigner)"
    else
        sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
        [[ -n "$sdk" ]] || die "apksigner not found: set APKSIGNER or ANDROID_HOME"
        APKSIGNER="$(find "$sdk/build-tools" -maxdepth 2 -name apksigner -type f 2>/dev/null | sort -V | tail -n 1)"
    fi
fi
[[ -n "${APKSIGNER:-}" && -x "$APKSIGNER" ]] || die "apksigner not found: set APKSIGNER or ANDROID_HOME"
command -v sha256sum >/dev/null 2>&1 || die "sha256sum is needed"

sha="$(sha256sum "$UNSIGNED" | cut -d ' ' -f 1)"
if [[ -n "$EXPECT" ]]; then
    [[ "$sha" == "$EXPECT" ]] || die "$base has SHA-256 $sha, the draft says $EXPECT: download it again"
    info "$base is the APK the workflow built ($sha)"
else
    echo "warning: no --expect: compare $sha with the unsigned-sha256 of the draft yourself" >&2
fi

info "signing $TAG with $KS"
sign=("$APKSIGNER" sign --alignment-preserved true --v1-signing-enabled false
      --v2-signing-enabled true --v3-signing-enabled true --ks "$KS" --out "$SIGNED")
[[ -n "$ALIAS" ]] && sign+=(--ks-key-alias "$ALIAS")
"${sign[@]}" "$UNSIGNED" || { rm -f "$SIGNED" "$SIGNED.idsig"; die "apksigner failed"; }
rm -f "$SIGNED.idsig"

info "checking the signature"
certs="$("$APKSIGNER" verify --verbose --print-certs "$SIGNED")" || { rm -f "$SIGNED"; die "the signed APK does not verify"; }
digest="$(sed -n 's/^Signer #1 certificate SHA-256 digest: \([0-9a-f]\{64\}\)$/\1/p' <<< "$certs")"
[[ -n "$digest" ]] || { rm -f "$SIGNED"; die "no certificate digest in the output of apksigner verify"; }
if [[ -f "$CERT_FILE" ]]; then
    want="$(grep -v '^#' "$CERT_FILE" | grep -E -o '^[0-9a-f]{64}' | head -n 1)"
    [[ "$digest" == "$want" ]] || { rm -f "$SIGNED"; die "signed with certificate $digest, but the app's is $want (scripts/release-certificate.sha256): wrong key"; }
    info "certificate $digest, the app's"
else
    echo "warning: scripts/release-certificate.sha256 is missing. This APK is signed with the certificate" >&2
    echo "  $digest" >&2
    echo "  Compare it with the one of the published releases (apksigner verify --print-certs on" >&2
    echo "  the APK of v1.2.1); if it is the same, write it into scripts/release-certificate.sha256" >&2
    echo "  (BUILDING.md, \"Once, before the first release\") and commit it." >&2
fi

if command -v apksigcopier >/dev/null 2>&1; then
    info "checking the signed APK is the unsigned one plus the signature (as IzzyOnDroid does)"
    apksigcopier compare "$SIGNED" --unsigned "$UNSIGNED" || { rm -f "$SIGNED"; die "apksigcopier: the signed APK is not the unsigned one plus its signature"; }
else
    echo "note: apksigcopier not installed: the signature is checked against the rebuild by" >&2
    echo "  verify-release.yml on GitHub Actions once the release is published." >&2
fi

info "writing SHA256SUMS"
(
    cd "$DIR"
    files=("$(basename "$SIGNED")")
    [[ -n "$SOURCE" ]] && files+=("$(basename "$SOURCE")")
    sha256sum -- "${files[@]}" > SHA256SUMS
    cat SHA256SUMS
)
echo
echo "Attach $(basename "$SIGNED") and SHA256SUMS to the draft release of $TAG, delete"
echo "$base from it and publish the release (not as a pre-release)."
