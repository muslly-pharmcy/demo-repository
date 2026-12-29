# المصلي صوت · Musaly Voice 0.5.0 beta

An Arabic task assistant for Android 8+ with a rule-based command parser. This separate beta uses application ID `com.musaly.secretary.voice`. It leaves the older app and its local drafts untouched. It cannot import them automatically. Disable duplicate notifications in the older app if both are installed.

## Try it

Tap the microphone and accept the speech-service notice, or type an Arabic command.

- أضف مهمة مراجعة المخزون — review and edit the proposed text before saving.
- إيش باقي عليّ؟ — get counts without reading the contents.
- اقرأ مهامي — read the latest five open tasks, excluding debt drafts.
- متى التذكير القادم؟ — check the next scheduled review in Aden time.

Voice input opens the phone's speech recognition activity. Spoken replies are off until the user explicitly enables them after a service notice, and use Android TextToSpeech. The button and orb stop queued or playing speech; leaving the screen stops speech. Both depend on installed services and Arabic support. Providers may process speech or text online. No direct Internet or microphone permission, continuous listening, general-purpose language model, financial posting, ERP access or cloud sync. App-private preferences are unencrypted and backup is disabled. Avoid sensitive information, including patient and financial details.

The task list supports local text search, open/completed task filters and a separate debt-draft filter. Counts remain totals across the complete local list.

## Reminders

Open التذكيرات and enable notifications. Pause or resume all three daily reviews inside the app without changing the device notification permission. On Android 12+ allow precise alarms for exact delivery. Otherwise the OS may delay notifications. General reviews are scheduled daily for 13:30, 17:00 and 21:00 in Asia/Aden. Text inside a task does not schedule a separate alarm. Reopen the app after a force-stop or permission change. Check delivery on your actual device.

## Build

Use JDK 17, Android SDK 35 and Gradle 8.10.2. From this directory run
`gradle :app:testDebugUnitTest :app:assembleDebug`.
The result uses a development signing key. Verify the signing certificate matches the installed app before upgrading. A differently signed APK cannot upgrade it; do not uninstall or clear data to bypass this. Uninstalling erases local drafts. This release is a beta, not a production-signed or physical-device-verified release.
