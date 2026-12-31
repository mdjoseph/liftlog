# LiftLog

A powerlifting training log and coach for Android, built with Kotlin, Jetpack Compose and SQLite.

## Features

- **Logging**: weight, reps, RPE/RIR per set, warm-ups, a note on each set, overall notes and a rating for how each lift felt.
- **Weekly plan**: a session for each training day, with sets × rep range, target effort and rest for each exercise. A workout can repeat on several days, linked so an edit to one updates the others; an exercise in several workouts can be updated on all of them at once.
- **Coach**: plans each lift's first set from your last session, then suggests every next set from the effort of the one before (same again, a bump, a drop, or a back-off weight after a heavy single). Training blocks ramp effort week by week, ending in a deload; starting one sets week 1's weights from your recent sessions, easing off for time away and recent fatigue.
- **PRs and e1RM**: rep maxes, a trend chart, a PR log, and an estimated total.
- **Warm-ups**: a lean ramp for barbell lifts, plate-loaded machines and the big dumbbell lifts (deadlifts start at floor height), as tap-to-fill sets that line up one after another as you log them. Built from the coach's weight or last session, or from the working weight you type for a lift with no history yet.
- **Pain-aware**: pain noted on early sets that the later sets don't mention counts as warmed out (a reminder next session, nothing more); pain still there on the last set holds the weight next time and trims the block start; two painful sets in a row suggest dropping or stopping.
- **Reviews**: rule-based reviews of the weekly plan (with an "Apply changes" checklist and Undo), of each workout including your notes, and of a single lift mid-workout. Unfinished work counts as progress until you finish.
- **Optional AI summary**: written by Gemini Nano on the phone itself through ML Kit GenAI. Nothing leaves the device. Each finished workout keeps its AI take, shown in History, with a Rewrite button.
- **Ask the coach**: ask about your plan in your own words ("where can I fit in more arm work?"). The on-device AI reads your whole week and the plan review, answers, and turns concrete suggestions into changes you can tick, apply and undo.
- **Exercise swaps**: similar exercises for each one in the plan, filtered by the equipment you have.
- **Tools**: rest timer (a −30/+30 during rest becomes that exercise's rest time on every day it's in), plate calculator (bar and plate-loaded machines), and CSV export.
- **Self-updating**: checks this repo's latest GitHub Release. `publish.sh` builds and signs the APK locally, then uploads it.

## Build

You need JDK 17 and the Android SDK (platform 35). Then run:

```sh
./gradlew testReleaseUnitTest assembleRelease
```

Release signing reads `keystore/keystore.properties` and `keystore/liftlog.jks`. Neither is in the repo, so other machines can only build an unsigned debug APK (`./gradlew assembleDebug`), and GitHub Actions does the same on every push to check that the tests pass and the app builds.

Releases: [github.com/mdjoseph/liftlog/releases](https://github.com/mdjoseph/liftlog/releases).
