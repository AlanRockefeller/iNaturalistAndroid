# Build and install iNat ID Test

Use the `main` branch of [this fork](https://github.com/AlanRockefeller/iNaturalistAndroid).
The isolated pager branch uses upstream packaging. The fork's test build needs the
`-PusePkce` flag. Omitting it selects the original package name and legacy sign-in.

## Automated builds

The [APK workflow](../.github/workflows/test-apk.yml) runs on pushes to this fork’s
`main` branch and can be dispatched manually on that branch. It compiles a public PKCE
client with [generated resources](../.github/scripts/configure-test-apk.py), scans the
APK for Google API keys, and checks its signature, package name and debug flag.
Only the signing step receives the two repository signing secrets. Only the configuration
and verification steps receive `GOOGLE_MAPS_ANDROID_API_KEY` from Actions. Gradle reads
the generated ignored resource. Only the signed APK is uploaded. The scan accepts the exact
configured Google key only in resources.arsc and requires it there when configured.
An empty secret selects keyless mode. The separate PR CI job runs without signing or Maps
secrets and scans the keyless APK. Review workflow and build changes before merging to main.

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

Keep **Maps SDK for Android only**. Restrict the key to `org.inaturalist.android.idtest`
and the APK signer. GitHub artifact `iNat-ID-Test-5f2b99e95d58.apk` was verified with
`apksigner`. Its SHA-1 is **D1:D7:6C:6A:40:F0:72:E1:BD:9D:37:16:9A:F2:B4:F5:B2:C4:17:25**.
The originally supplied C3:C4:E5:AB:CE:24:B9:6B:B2:01:CE:D8:DC:45:6E:DF:E2:48:D7:D8
does not match this APK. Correct the Google Cloud Android application restriction before
testing tiles. Both fingerprints (SHA-1 and SHA-256) of the existing GitHub signer are
checked during distribution. Keep that signer for updates.

The APK key is extractable. Never use an unrestricted key. Native map loads without cloud
map IDs use the Maps SDK SKU. This app requests neither cloud map IDs nor Dynamic Street
View. Google requires billing on the project. Review [Google’s current SKU rules](https://developers.google.com/maps/documentation/android-sdk/usage-and-billing)
and monitor usage, particularly after SDK or restriction changes. Consider a zero Street
View quota where supported. No Places, Geocoding, Geolocation or Time Zone web API is needed.
Android location permissions and Play services location are independent of the key.

## Location and privacy

* Explore continues to filter by iNaturalist place ID and boundary. Observation search
  sends typed names to Android Geocoder and iNaturalist v1 places/autocomplete. A large
  reserve may have an off-site centroid. Area radii and the 1 km native suggestion radius
  are starting estimates. Zoom and move to set accuracy. Rural coverage depends on the
  providers. Queries debounce for 450 ms, expire after 7.5 s and cache up to 16 successful
  results per lookup instance in memory. A system geocoder may keep working after cancellation.
* Decimal pairs such as `-10.577, -75.404` are parsed locally. A selected point or GPS fix
  may trigger reverse geocoding. Android can send the exact point to its provider even
  for obscured or private records. Automatic locality notes use town, state or province,
  and country when available. Rural labels can use a named feature or county. The app
  skips street address lines. No provider or no answer leaves manual locality editing
  available. Airplane mode prevents live requests while entering sensitive records.
* Map tiles and camera viewports reveal areas to Google and iNaturalist. Device location
  services may use network assistance. Pinned locations, nearby queries, suggestions
  and observation sync can send coordinates to iNaturalist. Public geoprivacy controls
  do not prevent these requests. PKCE builds disable Classic’s verbose tinylog output.
  Keep system diagnostics and screenshots private.

## Offline observation time

An automatic capture has a known instant. The editor shows UTC until a geographic zone
is known. A photo or manual clock is a local reading. A valid EXIF OffsetTimeOriginal
takes precedence over conflicting GPS. Otherwise changing draft coordinates recomputes
the instant from the same clock. Confirming an unchanged picker leaves the original
instant, seconds and offset intact. If moving a manually timed draft would turn a known
past instant into a future one, the editor keeps the instant, shows its local time in the
new zone and explains why. A future time entered directly is rejected before it replaces
the previous value. Original photo readings and existing saved zones are preserved. A location-free
reading stays unzoned, carried internally as UTC calendar fields without sending a
fabricated instant. The server may interpret an unzoned reading using account defaults.
Verify the clock before sync. Account registration uses the existing iNaturalist zone
name table. Empty libraries no longer trigger changes to account preferences.

A new observation with a resolved future capture time stays on the device. My
Observations labels it “Upload paused.” Correct its date or time and save to make it
eligible for sync. The clock passing the original time does not release a held draft.
Other eligible observations can still upload. A failed batch no longer immediately
restarts itself or shows the successful upload banner.

The uncompressed asset uses a one-degree offset table and clipped polygons with holes,
mapped lazily from the APK. No startup polygon load or separate service is required.
We chose [timezone-boundary-builder 2026f](https://github.com/evansiroky/timezone-boundary-builder/releases/tag/2026f)
with distinct geographic zones, avoiding the JVM initialization of [TimeShape](https://github.com/RomanIakovlev/timeshape)
and Python runtime of [timezonefinder](https://timezonefinder.readthedocs.io/). Android supplies
the date-specific rules, so keep system time zone updates current. Current borders are
used for historical observations. Simplification (0.0005 degrees), GPS uncertainty,
islands, coastlines and disputed areas can affect results. Oceans and conflicting
polygon matches return no zone. DST gaps remain unresolved. Repeated times without
an explicit offset use the platform parser’s choice.

The [derived database](../iNaturalist/src/main/assets/zones.tzb) is © OpenStreetMap
contributors and timezone-boundary-builder contributors under [ODbL 1.0](https://opendatacommons.org/licenses/odbl/1-0/).
Keep [the notice](../iNaturalist/src/main/assets/timezone-notice.txt), attribution and
access to the database and generator when redistributing. Normal builds use the checked-in
asset. To update, review upstream changes and licensing, download the full land archive,
verify its SHA-256 independently, update the digest in the generator and refresh both notices
and tests. Shapely is a build-time tool only (BSD-3-Clause).

```sh
curl -fL https://github.com/evansiroky/timezone-boundary-builder/releases/download/2026f/timezones.geojson.zip -o /tmp/zones.zip
python3.14 -m venv /tmp/zoneenv
/tmp/zoneenv/bin/pip install shapely==2.1.2 numpy==2.5.5
/tmp/zoneenv/bin/python .github/scripts/build-zones.py /tmp/zones.zip
sha256sum iNaturalist/src/main/assets/zones.tzb
./gradlew -PusePkce :iNaturalist:testDebugUnitTest :iNaturalist:assembleDebug
```

The 2026f asset SHA-256 is `5ffcb44d8e13ac7a6e791c3bd435f6daadcb1a241727a7b303d4638c1c4a4188`.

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

## Samsung S24 Ultra field checks

1. Verify the signer, install over the GitHub build and confirm Classic remains separate.
   Test PKCE login, then Explore terrain/satellite, a taxon, a mission, observation
   details and the editor with location permission granted and denied.
2. In Explore choose an iNaturalist boundary and verify the filter. In the editor type
   Oxapampa, Oaxaca, Bogotá, a reserve and a street in rapid succession. Select a result,
   refine the point, try a decimal pair, current GPS, pinned places and manual locality.
   Save and reopen. Repeat offline with no tiles and verify manual edits survive.
3. In a new draft, move from Peru to Kathmandu, confirm the unchanged time and date,
   then move back. Verify that the original Peru date and time return, including across
   midnight. An actual edit to a past time should retain that local reading where valid.
   Discard the draft using Back and confirm the discard.
4. Set the phone to California. Offline, import Peruvian and Mexican photos near midnight
   with and without offsets and GPS. Check 2021 versus 2023 Mexican summer times,
   cross a zone boundary, edit the time, rotate and reopen. Confirm an existing saved
   observation retains its original time when only its description changes.
5. Only with a real observation you intend to publish, sync and compare the website’s
   date, local clock, location and privacy. Follow the [pager test](explore-identifications.md)
   through 112 observations, opening and canceling Add ID repeatedly. Check Maps usage
   in Cloud Console after the run.
