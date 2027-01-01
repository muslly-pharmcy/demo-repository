# Omega 0.7.1 debug

- Candidate 900615e8e42a120e30354a10b417c18c91feed74, Android build 53168549579. This QA job downloads the candidate by run ID and verifies SHA256SUMS. It does not re-sign or rebuild it.
- The 0.6.0 checkpoint uses the application ID ending in .offline. The .voice candidate installs separately. An older .voice installation needs a matching signing key for in-place updates. Do not remove local data to resolve a signing conflict.
- Local JVM checks against the candidate (JDK 21), synthetic inputs only. Command routing 22/24. Misses were “ياخي دوّن لي أراجع الكشف” and “إيش معانا ذلحين؟”, both routed to UNKNOWN. No model quality inference. ContextCheck passed with a recording fake model. No pretraining contamination guarantee.
- Reproduce from repository root with the following commands.

```bash
d=musaly-secretary/app/src/main/java/com/musaly/secretary
out=$(mktemp -d)
javac -encoding UTF-8 -d "$out" "$d"/{Draft,AdenSchedule,Assistant,ConversationSession,ConfirmedPlanningContext,ConstraintPlanner,ManualPlanInput}.java omega-qa/*.java
java -cp "$out" com.musaly.secretary.AdenCommands
java -cp "$out" com.musaly.secretary.ContextCheck
```

The Android job uses synthetic legacy state on a disposable emulator. Reinstalling the same artifact tests retention only. It does not establish upgrade compatibility with an earlier certificate. Android UI elapsed time includes automation overhead. Emulator thermal and battery readings are not physical phone measurements. Offline speech, model quality, real device testing and the 30-day evaluation are still pending.

## Android 13 regression and replacement

- Do not install 0.7.1. Run 53168817185 launched and found the legacy row, but its XML assertion failed. Run 53169375031 confirmed synthetic row migration and the independent follow-up flag, then failed to restart the app. The XML string contained a trailing newline and four spaces. The parser treated indentation as an extra record.
- Replacement 0.7.2 (9) candidate 0cbef01b2566517d836804be8217cb013e7d634f, Android build 53169908882. Removed the trailing delimiter, ignored indentation-only rows and added a regression test for real Android serialization. See the Android job on this commit for retest results.

Run 53169988589 on 0.7.2 confirmed Android 13 launch, migration, relaunch after writing a synthetic debt draft, verified GGUF import and one offline reply (64 s including UI automation). The agenda test failed because ADB typing produced only "s" instead of "synthetic", while the lookup expected the complete name. The follow-up job verifies a single-character fixture before saving. It skips the already-proven model download and inference. See commit 6ad9d546c47a414eba86af05b3a9e0e84892ccd0 for that test harness.
