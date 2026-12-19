# PEYK Android Release Signing

Application ID: `peyk.azerakhsh.ir`

## Build variants

- `release`: signed with the permanent PEYK app-signing key. Use this APK for third-party stores.
- `playRelease`: signed with the separate upload key. Use this AAB for Google Play App Signing enrollment and uploads.
- `debug`: remains signed with the existing Android debug key.

The `playRelease` manifest removes `REQUEST_INSTALL_PACKAGES`. The app's APK-install helper is not part of the core messaging function and this permission is restricted by Google Play policy.

## Repository Secrets

Add the following six values under Settings > Secrets and variables > Actions > Repository secrets:

- `PEYK_APP_SIGNING_KEYSTORE_BASE64`
- `PEYK_APP_SIGNING_STORE_PASSWORD`
- `PEYK_APP_SIGNING_KEY_PASSWORD`
- `PEYK_UPLOAD_KEYSTORE_BASE64`
- `PEYK_UPLOAD_STORE_PASSWORD`
- `PEYK_UPLOAD_KEY_PASSWORD`

Never commit either JKS file, passwords, Base64 keystore content, or any secret file to this repository.

## GitHub Actions

Run the `Android Release` workflow manually from Actions, or push a version tag such as `v1.0.0`.

Outputs:
- Signed third-party-store APK
- Signed Google Play AAB
- R8 mapping files for both variants

The main app-signing key must be retained for the lifetime of the app. Register the corresponding key with Play App Signing when configuring the Play Console app. Do not lose or replace it.
