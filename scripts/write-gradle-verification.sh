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
# Needs the Android SDK with the NDK and CMake of app/build.gradle.kts.
# Usage: scripts/write-gradle-verification.sh

set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"
KEPT="scripts/gradle-verification-metadata.xml"
USED="gradle/verification-metadata.xml"
trap 'rm -f "$USED"' EXIT
rm -f "$USED"
[[ -f "$KEPT" ]] && cp "$KEPT" "$USED"
./gradlew --write-verification-metadata sha256 clean assembleRelease \
    --no-build-cache --no-configuration-cache --no-daemon
cp "$USED" "$KEPT.part"
mv "$KEPT.part" "$KEPT"
echo "Written: $KEPT. Read it (git diff $KEPT), then commit it."
