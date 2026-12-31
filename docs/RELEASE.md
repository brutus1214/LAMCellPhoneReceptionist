# Stable APK signing and GitHub releases

Keep the signing key private and backed up. Never commit it to Git. Use the same key for all future updates; a different key requires uninstalling, which deletes local customer records.

Create a key using Android Studio's **Build > Generate Signed App Bundle / APK > APK > Create new**, or `keytool`. Keep its passwords in a password manager. Set these GitHub repository Actions secrets:

- `LAM_KEYSTORE_BASE64`: Base64 encoding of the release `.jks` bytes.
- `LAM_STORE_PASSWORD`: keystore password.
- `LAM_KEY_ALIAS`: signing alias.
- `LAM_KEY_PASSWORD`: alias password.

Run **Actions > Signed Android release > Run workflow**, using a version tag such as `v0.1.0`. The workflow tests/builds, signs, then publishes `LAMReceptionist.apk` and `SHA256SUMS.txt` as release assets. Increase `versionCode` and `versionName` in `app/build.gradle.kts` for later releases. The installer follows the latest release.

The initial locally built APK must use this same release key if you want to update it through future GitHub releases without uninstalling. Never publish signing secrets in an issue, release, workflow file or this repository.
