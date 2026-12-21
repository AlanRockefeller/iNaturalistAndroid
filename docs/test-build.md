# Build and install iNat ID Test

Use the `main` branch of [this fork](https://github.com/AlanRockefeller/iNaturalistAndroid).
The isolated pager branch uses upstream packaging. The fork's test build needs the
`-PusePkce` flag. Omitting it selects the original package name and legacy sign-in.

## Automated builds

The [APK workflow](../.github/workflows/test-apk.yml) runs on pushes to this fork’s
`main` branch and can be dispatched manually on that branch. It compiles a public PKCE
client with [keyless configuration](../.github/scripts/configure-test-apk.py), scans the
APK for Google API keys, and checks its signature, package name and debug flag.
Only the signing step receives the two repository signing secrets.

To compile the same source locally in a clean checkout, run these commands instead
of the local configuration instructions below. Gradle uses your local debug certificate.

```sh
python3 .github/scripts/configure-test-apk.py
./gradlew -PusePkce :iNaturalist:assembleDebug
```

Compare the downloaded file’s SHA-256 with the run summary and check its signer using
`apksigner verify --print-certs path/to/file.apk`. The GitHub signing certificate SHA-256 is
`0AB9A0BFB88FC2AC7779B009E0BA478B8A42E91A644EED95DC2AD59DF174B57B`.

## Local setup

The build was checked using JDK 21, Android SDK 36 and the included Gradle wrapper.
Set `ANDROID_HOME` to your SDK and install the Android platform tools. From the repo root
on Linux or macOS, run these commands in a new checkout. They create ignored local files.

```sh
sed -E 's/<!-- *</</;s/> *-->/>/;s/(name="oauth_client_secret">)xxx/\1/' \
  iNaturalist/src/main/res/values/config.example.xml > iNaturalist/src/main/res/values/config.xml
sed 's/"org.inaturalist.android"/"org.inaturalist.android.idtest"/g' \
  iNaturalist/google-services.example.json > iNaturalist/google-services.json
```

The sample Google Services file permits compilation without a live Firebase project.
The placeholders are sufficient for compilation only. Before testing, edit
`iNaturalist/src/main/res/values/config.xml` locally.

| Resource | Value |
| --- | --- |
| `oauth_client_id` | Public ID from your iNaturalist OAuth registration |
| `oauth_client_secret` | Leave empty for PKCE |
| `jwt_anonymous_api_secret` | Leave empty. Sign in before requesting suggestions |
| `gmaps2_api_key` | Android-restricted Google Maps Platform key |

Replace the example support address and help URL before distributing a build.
The test build disables the legacy account deletion flow, which requires a separate
scope and password verification. Manage the account on the iNaturalist website.

## Browser login

Register a [public iNaturalist application](https://www.inaturalist.org/oauth/applications).
Uncheck **Confidential**. This fork uses the following exact redirect URI.

```text
io.github.alanrockefeller.inatidtest:/oauth2redirect
```

For a separate distribution, choose a unique reverse-domain scheme you control and update
both `appAuthRedirectScheme` in [build.gradle](../iNaturalist/build.gradle) and `REDIRECT` in
[BrowserLoginActivity](../iNaturalist/src/main/java/org/inaturalist/android/BrowserLoginActivity.java).
AppAuth opens the browser, generates a fresh S256 challenge and exchanges the returned
code. The app checks state and fetches the login before starting sync.
See the [iNaturalist OAuth reference](https://www.inaturalist.org/pages/api+reference).

## Maps and signing

Enable Maps SDK for Android and Places API (New). Restrict the key to
`org.inaturalist.android.idtest` and the SHA-1 of the certificate that signs your APK.
Find the debug certificate with `./gradlew :iNaturalist:signingReport`. A new machine
usually has a different debug signing certificate. Keep a consistent signing key for updates.
The legacy Time Zone web service may fail with an Android-restricted key. Keep the
restriction in place and use a secured backend for server-side credentials.

## Build and install

```sh
./gradlew -PusePkce :iNaturalist:assembleDebug
adb install -r iNaturalist/build/outputs/apk/debug/iNaturalist-debug.apk
```

The test APK uses the local debug signing certificate with debugging and Android backup
disabled. It has separate storage from the official app. If an existing test install has a
different signer, Android will reject the update. Preserve any unsynced observations before
considering removal. Never uninstall the official app to resolve a test package conflict.

Open **iNat ID Test**, choose **Log In**, and authorize in the browser. Confirm that Android
returns to the observation list. Then follow the [Explore test plan](explore-identifications.md).
For an APK received directly from a trusted builder, use the Android package installer and
confirm the app name. Avoid older private builds with embedded OAuth credentials.

## Before sharing

Treat every resource in an APK as public. Keep client secrets, tokens, local configuration,
signing keys and device logs out of Git and release attachments. Restrict the Maps key
and verify the final package, signing certificate and callback. The test server is the
live iNaturalist service, so submitting a test identification affects a real observation.
