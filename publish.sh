#!/usr/bin/env bash
# Builds a signed release and offers it to the phone's updater.
#   ./publish.sh "What's new in this version"
# Bump versionCode in app/build.gradle.kts first: the phone only takes a higher one.
set -euo pipefail
cd "$(dirname "$(readlink -f "$0")")"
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
ls -1t dist/LiftLog-*.apk | tail -n +4 | xargs -r rm --
echo "Published LiftLog $NAME ($CODE)"
