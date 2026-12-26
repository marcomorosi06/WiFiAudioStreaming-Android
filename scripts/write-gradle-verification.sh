#!/usr/bin/env bash
# Writes scripts/gradle-verification-metadata.xml: the SHA-256 of every file
# Gradle downloads for the release build (plugins, libraries, their metadata),
# starting from the file already there, so that only what is new is added.
# checkLicenceInventory runs too (it resolves releaseRuntimeClasspath), and
# licence-inventory.lock is left as it was.
# Read the diff, then commit it.
#
# The file lives in scripts/, not in gradle/: Gradle reads gradle/verification-
# metadata.xml on every build, and an IDE asks for files no release needs
# (sources, javadoc) that it would refuse. The release build (and IzzyOnDroid's
# rebuild, .github/izzyondroid/) copies it into gradle/ and runs with
# --dependency-verification=strict: every file of the APK is checked there,
# and nothing is trusted by name or pattern.
#
# Gradle runs with an empty home of its own (deleted at the end): with the usual
# one it leaves out the files it had already read for another build, and the
# release, which starts from nothing, then refuses them.
#
# Needs the Android SDK with the NDK and CMake of app/build.gradle.kts.
# Usage: scripts/write-gradle-verification.sh

set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"
KEPT="scripts/gradle-verification-metadata.xml"
USED="gradle/verification-metadata.xml"
# Not in /tmp, which is often in memory: this takes a few GB.
CACHE="${XDG_CACHE_HOME:-$HOME/.cache}"
mkdir -p "$CACHE"
CLEAN="$(mktemp -d "$CACHE/wfas-gradle.XXXXXX")"
# The JDKs Gradle downloaded before are still found there.
JDKS="$(find "${GRADLE_USER_HOME:-$HOME/.gradle}/jdks" -path '*/bin/javac' 2>/dev/null | sed 's|/bin/javac$||' | paste -sd, - || true)"
trap 'rm -f "$USED"; rm -rf "$CLEAN"' EXIT
rm -f "$USED"
[[ -f "$KEPT" ]] && cp "$KEPT" "$USED"
export GRADLE_USER_HOME="$CLEAN"
./gradlew ${JDKS:+"-Porg.gradle.java.installations.paths=$JDKS"} --write-verification-metadata sha256 clean assembleRelease \
    --no-build-cache --no-configuration-cache --no-daemon
cp "$USED" "$KEPT.part"
mv "$KEPT.part" "$KEPT"
echo "Written: $KEPT. Read it (git diff $KEPT), then commit it."
