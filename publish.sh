#!/usr/bin/env bash
# Builds a signed release and publishes it as a GitHub Release, where the app's updater finds it.
#   ./publish.sh "What's new in this version"
# Bump versionCode in app/build.gradle.kts first: the phone only takes a higher one.
# Commit and push first, so the release tag points at the code it was built from.
# The APK is signed here; the signing key never leaves this machine.
set -euo pipefail
cd "$(dirname "$(readlink -f "$0")")"
REPO=mdjoseph/liftlog

git fetch -q origin main
if [[ -n "$(git status --porcelain)" || "$(git rev-parse HEAD)" != "$(git rev-parse origin/main)" ]]; then
    echo "Commit and push your changes first, so the release matches the code on GitHub." >&2
    exit 1
fi
export JAVA_HOME="$HOME/.local/jdk17" PATH="$HOME/.local/jdk17/bin:$PATH"

./gradlew assembleRelease --console=plain -q
APK=app/build/outputs/apk/release/app-release.apk
read -r CODE NAME < <("$HOME/Android/Sdk/build-tools/34.0.0/aapt" dump badging "$APK" |
    sed -n "s/^package: .*versionCode='\([0-9]*\)' versionName='\([^']*\)'.*/\1 \2/p")

mkdir -p dist
if [[ -f dist/latest.json ]] && (( CODE <= $(python3 -c 'import json; print(json.load(open("dist/latest.json"))["versionCode"])') )); then
    echo "versionCode $CODE isn't higher than the published one: bump it in app/build.gradle.kts" >&2
    exit 1
fi
cp "$APK" "dist/LiftLog-$CODE.apk"
cp "$APK" LiftLog.apk
SHA=$(sha256sum "dist/LiftLog-$CODE.apk" | cut -d' ' -f1)
python3 - "$CODE" "$NAME" "$SHA" "${1:-}" <<'PY'
import json, sys
code, name, sha, notes = sys.argv[1:]
json.dump({"versionCode": int(code), "versionName": name, "apk": f"LiftLog-{code}.apk",
           "sha256": sha, "notes": notes}, open("dist/latest.json.tmp", "w"), indent=1)
open("dist/index.html", "w").write(f"""<!DOCTYPE html><html><head><meta name="viewport" content="width=device-width,initial-scale=1"><title>LiftLog</title>
<style>body{{font-family:sans-serif;background:#121212;color:#eee;padding:24px;text-align:center}}a{{display:block;margin:40px auto;padding:22px;background:#FF6B3D;color:#1A0A04;font-size:22px;font-weight:bold;border-radius:14px;text-decoration:none}}</style></head>
<body><h1>LiftLog {name}</h1><a href="LiftLog-{code}.apk" download>Download LiftLog.apk</a><p>Then tap the download notification and choose Install.</p></body></html>""")
PY
mv dist/latest.json.tmp dist/latest.json

# The release's own latest.json gives the full download address, so the app never mixes up versions.
REL=$(mktemp -d)
python3 - "$NAME" "$CODE" "$REPO" dist/latest.json "$REL/latest.json" <<'PY'
import json, sys
name, code, repo, src, dst = sys.argv[1:]
d = json.load(open(src))
d["apk"] = f"https://github.com/{repo}/releases/download/v{name}/LiftLog-{code}.apk"
json.dump(d, open(dst, "w"), indent=1)
PY
gh release create "v$NAME" "dist/LiftLog-$CODE.apk" "$REL/latest.json" --repo "$REPO" \
    --target "$(git rev-parse HEAD)" --title "LiftLog $NAME" --notes "${1:-LiftLog $NAME}" >/dev/null
rm -rf "$REL"
ls -1t dist/LiftLog-*.apk | tail -n +4 | xargs -r rm --
echo "Published LiftLog $NAME ($CODE): https://github.com/$REPO/releases/tag/v$NAME"
