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
