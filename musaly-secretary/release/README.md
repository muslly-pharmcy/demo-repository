# Durable Musaly Android release contract

## Recovery choice
- The exact 0.7.2 and 0.7.3 debug artifacts have the same application ID but different certificates. Hosted debug keys are not a release identity. Do not uninstall, clear data, or distribute an unsigned/differently signed APK as an update.
- When the actual installed APK's verified public certificate and its existing private signing key are available legitimately, retain the app ID, use that original key and a higher versionCode, and run the upgrade gate plus a physical-device migration test.
- If the original signing key is unavailable, Android will not support a normal in-place update with a new unrelated key. Keep the old installation. Establish one new permanent application ID and one owner-controlled release key, after explicit decision; the separately named 0.7.3 pilot is not the permanent identity.
- The old 0.7.2 source has app-private preferences and no exposed full export path found in MainActivity. Do not claim automatic migration. The owner can retain the old app while a user-controlled transfer is prepared, reviewed, and verified. Never extract or upload private records without authorization.

## Permanent signing process
1. Maintain an encrypted release keystore in the owner's secure signing environment with a separately protected backup; restrict access. Do not store the keystore, passwords or private key in the public repository, logs, APK, chat or public artifacts.
2. Record the chosen application ID, public SHA-256 certificate fingerprint, and accepted versionCode in a release manifest tracked under revision control. Do not rotate a key or app identity without documented approval and proven migration path.
3. Build unsigned release APK; sign on the protected machine or approved protected signing environment. Do not deliver a Debug APK as stable. Verify signed APK with built-in Android build tools.
4. Run verify_upgrade.py against the last accepted signed APK and new signed candidate with the approved application ID and certificate fingerprint. A mismatch, non-increasing version, unverified signature or unsupported rotation fails closed.
5. Test the actual prior/new APK pair on a disposable Android 13 instance using synthetic records. Verify retained tasks and settings, no duplicated reminders, restart, and any schema migrations. Separately test the user's actual phone before labeling Stable. Keep prior signed artifact and its SHA-256; no destructive rollback.
6. Use the same release identity for every subsequent release. Retain actual evidence, including APK public certificate, checksum, version, commit, test logs. No release until durable custody and upgrade verification.

The CI workflow here tests the *guard* against exact incompatible artifacts and a one-time disposable test key only. It does not create or possess the user's permanent private key, approve a stable APK, transfer personal records, or establish phone upgrade compatibility.
