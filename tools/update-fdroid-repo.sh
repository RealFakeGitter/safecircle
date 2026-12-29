#!/usr/bin/env bash
# Rebuild the self-hosted F-Droid repository published at docs/fdroid/repo.
#
# The repository index is signed with a dedicated repo key that is NOT in git
# (it is separate from the APK signing key). Keep a safe backup of it.
#
# Usage:
#   SAFECIRCLE_REPO_KEYSTORE=/path/to/safecircle-fdroid-repo.jks \
#   [SAFECIRCLE_REPO_KEYPASS=...] \
#   bash tools/update-fdroid-repo.sh [path/to/SafeCircle-<version>.apk]
#
#   SAFECIRCLE_REPO_KEYPASS defaults to the contents of
#   ${SAFECIRCLE_REPO_KEYSTORE%.jks}.pass next to the keystore.
#   FDROID_WORKDIR   scratch folder (default /tmp/safecircle-fdroid-repo)
#   FDROID_CMD       fdroid command (default: "fdroid" if on PATH, else
#                    "python3 -m fdroidserver")
#   FDROID_PYTHONPATH extra PYTHONPATH for fdroidserver (e.g. a --target pip dir)
#
# Requires: fdroidserver, a JDK (keytool, jarsigner) and the release APK
# (default: build/app.apk, freshly built with tools/build-apk.sh).
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
PKG="com.buddyapps.safecircle"
REPO_URL="https://realfakegitter.github.io/safecircle/fdroid/repo"
META="$ROOT/fastlane/metadata/android/en-US"

KEYSTORE="${SAFECIRCLE_REPO_KEYSTORE:-}"
if [ -z "$KEYSTORE" ] || [ ! -f "$KEYSTORE" ]; then
  echo "error: set SAFECIRCLE_REPO_KEYSTORE to the repo signing keystore (.jks)" >&2
  exit 1
fi
KEYPASS="${SAFECIRCLE_REPO_KEYPASS:-}"
if [ -z "$KEYPASS" ]; then
  PASSFILE="${KEYSTORE%.jks}.pass"
  if [ -f "$PASSFILE" ]; then KEYPASS="$(cat "$PASSFILE")"; fi
fi
if [ -z "$KEYPASS" ]; then
  echo "error: set SAFECIRCLE_REPO_KEYPASS or provide $PASSFILE" >&2
  exit 1
fi

VC="$(sed -n 's/^versionCode=//p' "$ROOT/app.properties" | tr -d '\r')"
VN="$(sed -n 's/^versionName=//p' "$ROOT/app.properties" | tr -d '\r')"
APK="${1:-$ROOT/build/app.apk}"
if [ ! -f "$APK" ]; then
  echo "error: APK not found: $APK (build it first with tools/build-apk.sh)" >&2
  exit 1
fi

WORK="${FDROID_WORKDIR:-/tmp/safecircle-fdroid-repo}"
rm -rf "$WORK"
mkdir -p "$WORK/repo" "$WORK/archive" "$WORK/metadata/$PKG/en-US/phoneScreenshots" "$WORK/metadata/$PKG/en-US/changelogs"

# --- app metadata for the repo index -------------------------------------
cp "$META/images/icon.png" "$WORK/icon.png"
cp "$META/images/icon.png" "$WORK/metadata/$PKG/en-US/icon.png"
cp "$META"/images/phoneScreenshots/* "$WORK/metadata/$PKG/en-US/phoneScreenshots/"
cp "$META"/changelogs/*.txt "$WORK/metadata/$PKG/en-US/changelogs/" 2>/dev/null || true

cat > "$WORK/metadata/$PKG.yml" <<'YAML'
Categories:
  - Security
License: SafeCircle Free Safety License 1.0
AuthorName: SafeCircle
WebSite: https://github.com/RealFakeGitter/safecircle
SourceCode: https://github.com/RealFakeGitter/safecircle
IssueTracker: https://github.com/RealFakeGitter/safecircle/issues
RepoType: git
Repo: https://github.com/RealFakeGitter/safecircle.git
Summary: Free, dark public-registry search and alerts — never for sale
Description: |
  SafeCircle is a free, natively dark community-safety app for Android. It
  searches the official U.S. Department of Justice national sex offender public
  registry (NSOPW), shows offense and conviction summaries read from official
  state registry pages, opens official state records inside the app, shows
  registered locations on a map, can alert you when registered addresses are
  near your phone, and helps you find news, court records and international
  registry information.

  No ads, no accounts, no tracking. Free to fork, never for sale — no one
  should pay for safety.
YAML

# --- signing config (contains the password: keep it in the scratch folder) -
umask 077
cat > "$WORK/config.yml" <<YAML
repo_url: $REPO_URL
repo_name: SafeCircle
repo_description: "SafeCircle — free community-safety app. Free to fork, never for sale."
repo_icon: icon.png
repo_keyalias: safecircle
keystore: $KEYSTORE
keystorepass: $KEYPASS
keypass: $KEYPASS
keydname: CN=SafeCircle Repo, OU=SafeCircle, O=SafeCircle, C=US
archive_older: 0
make_current_version_link: false
YAML

# --- the APK -------------------------------------------------------------
cp "$APK" "$WORK/repo/${PKG}_${VC}.apk"

# --- run fdroid update ---------------------------------------------------
if [ -n "${FDROID_PYTHONPATH:-}" ]; then
  export PYTHONPATH="$FDROID_PYTHONPATH${PYTHONPATH:+:$PYTHONPATH}"
fi
if [ -n "${FDROID_CMD:-}" ]; then
  FDROID="$FDROID_CMD"
elif command -v fdroid >/dev/null 2>&1; then
  FDROID="fdroid"
else
  FDROID="python3 -m fdroidserver"
fi
# shellcheck disable=SC2086
(cd "$WORK" && $FDROID update)

# --- publish the repo files into docs/fdroid/repo ------------------------
DEST="$ROOT/docs/fdroid/repo"
rm -rf "$DEST"
mkdir -p "$DEST"
python3 - "$WORK/repo" "$DEST" <<'PY'
import os, shutil, sys
src, dst = sys.argv[1], sys.argv[2]
for root, dirs, files in os.walk(src):
    dirs[:] = [d for d in dirs if not d.startswith('.') and not (root == src and d == 'status')]
    rel = os.path.relpath(root, src)
    for f in files:
        if f.startswith('.'):
            continue
        p = os.path.join(root, f)
        if os.path.islink(p):
            continue
        out = os.path.join(dst, rel, f) if rel != '.' else os.path.join(dst, f)
        os.makedirs(os.path.dirname(out), exist_ok=True)
        shutil.copyfile(p, out)
PY

echo
echo "Published SafeCircle $VN (versionCode $VC) to $DEST"
echo "Repo URL:   $REPO_URL"
echo "Fingerprint: $(keytool -list -v -keystore "$KEYSTORE" -storepass "$KEYPASS" -alias safecircle 2>/dev/null | sed -n 's/^[[:space:]]*SHA256: //p' | head -1)"
echo "Now commit docs/fdroid/repo and push to main; GitHub Pages serves the docs/ folder."
