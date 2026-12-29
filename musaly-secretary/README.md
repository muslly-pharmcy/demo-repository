# Musaly AI Secretary • 0.3.0 beta

Isolated Android app for local Arabic tasks and debt drafts. Drafts can be edited or deleted with confirmation. Completing a task never records payments. The app reads previous 0.2 task entries, keeps drafts in private, unencrypted app preferences, and disables system backup. Do not enter sensitive, patient or financial data. No Internet permission, voice, AI inference, ERP connection or cloud sync.

## Build

JDK 17, Android SDK 35, build tools 34.0.0, Gradle 8.10.2. From this directory run
`gradle :app:testDebugUnitTest :app:assembleDebug`.
The result is a development APK for Android 8+. Only install updates signed with the same key. Uninstalling erases local drafts.

## Reminders

Allow notifications on first use and check the schedule card. On Android 12+ allow precise alarms for exact delivery. Otherwise the OS may delay notifications. Daily slots are 13:30, 17:00 and 21:00 in Asia/Aden regardless of the device time zone. Open the app after installing or force-stopping it and after changing permissions. Recheck permission behavior on the intended phone before relying on the reminders.
