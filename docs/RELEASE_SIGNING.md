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

## Current signing certificate fingerprints

The credentials originally discussed in the assistant conversation were rotated. The current repository secrets contain a new key pair. Keep these SHA-256 fingerprints for verification:

- PEYK app-signing certificate (market APK): `BC:ED:A4:DB:62:12:DB:FB:88:B0:8B:0B:8B:E7:E5:00:37:68:D4:6C:2F:D6:91:89:9B:E7:F2:96:9C:86:2F:D0`
- PEYK upload certificate (Google Play AAB upload): `73:80:43:5F:BC:CD:2E:D6:B0:26:AA:71:86:FB:C5:5F:96:3D:E2:0B:AB:2D:68:DF:F2:3F:58:5D:CC:1F:B8:FB`

The PEYK app-signing public certificate is stored in `docs/keys/peyk-app-signing-certificate.pem`. The upload public certificate is included in the offline key-backup package. These are public certificates only; never commit the private JKS keystores or passwords.

The Play upload key is not the final Google Play app-signing key. During Play App Signing enrollment, import the PEYK app-signing key as the app-signing key using Google's supported key-transfer process, so Play-distributed APKs retain the same signing identity as third-party-store APKs.
