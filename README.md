# LiftLog

A powerlifting training log and coach for Android, built with Kotlin, Jetpack Compose and SQLite.

## Features

- **Logging**: weight, reps, RPE/RIR per set, warm-ups, notes and a rating for how each lift felt.
- **Weekly plan**: a session for each training day, with sets × rep range, target effort and rest for each exercise.
- **Coach**: suggests the next weight from your last session. Training blocks ramp effort week by week, ending in a deload.
- **PRs and e1RM**: rep maxes, a trend chart, a PR log, and an estimated total.
- **Reviews**: rule-based reviews of each workout (including your notes) and of the weekly plan, with an "Apply changes" checklist and Undo.
- **Optional AI summary**: written by Gemini Nano on the phone itself through ML Kit GenAI. Nothing leaves the device.
- **Exercise swaps**: similar exercises for each one in the plan, filtered by the equipment you have.
- **Tools**: rest timer, plate calculator (bar and plate-loaded machines), and CSV export.
- **Self-updating**: checks this repo's latest GitHub Release. `publish.sh` builds and signs the APK locally, then uploads it.

## Build

You need JDK 17 and the Android SDK (platform 35). Then run:

```sh
./gradlew testReleaseUnitTest assembleRelease
```

Release signing reads `keystore/keystore.properties` and `keystore/liftlog.jks`. Neither is in the repo, so other machines can only build an unsigned debug APK (`./gradlew assembleDebug`), and GitHub Actions does the same on every push to check that the tests pass and the app builds.

Releases: [github.com/mdjoseph/liftlog/releases](https://github.com/mdjoseph/liftlog/releases).
