# Release checklist

- [x] Identify predecessor and application ID.
- [x] Independently review local candidate source.
- [ ] Android JUnit, lint and APK build on exact commit.
- [ ] Verify debug package, launcher, certificate, SHA-256.
- [ ] Observe install, launch and RTL on Android 13; test existing data upgrade without uninstalling.
- [ ] Test voice and notification delivery on device.
- [ ] Verify encrypted memory/migrations and performance before Stable.
- [ ] Owner-managed production signing and independent release acceptance.

Do not uninstall a previous version to evade a signature mismatch; preserve user data.
