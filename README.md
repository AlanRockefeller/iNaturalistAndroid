# iNat ID Test for Android Classic

An unofficial fork of [iNaturalist Android Classic](https://github.com/inaturalist/iNaturalistAndroid)
for testing long identification sessions in Explore. This fork preserves the original
[MIT license](LICENSE) and Git history. It is independent of the official React Native app.

**What changed.** On a Galaxy S24 Ultra, opening Add ID on observation 46 crashed the viewer
and returned to Explore. After the pager fix the same phone reached observation 112, opening
and canceling ID confirmation seven times. No identifications were posted during this test.

A tester submitting IDs then still crashed after about 45. The current version fixes two more
causes. Tapping Add ID on an observation with many identifications could exceed an Android size
limit, and every page viewed stayed in memory until the app ran out. An emulator session of
100 submitted IDs now stays at about 20 MB of Java heap, where the previous release passed
340 MB after 20.

- [Crash report, reproduction steps and measurements](docs/explore-identifications.md)
- [Build and install iNat ID Test alongside Classic](docs/test-build.md)

## Source code changes

This fork is based on official iNaturalist commit
[952fd84](https://github.com/inaturalist/iNaturalistAndroid/commit/952fd84b6cdfe59c1b0a7ffae9d6cdba24ef78e7).
The comparisons below are pinned to that commit, so they stay accurate as the official app changes.

- [Explore crash fix only](https://github.com/inaturalist/iNaturalistAndroid/compare/952fd84b6cdfe59c1b0a7ffae9d6cdba24ef78e7...AlanRockefeller:iNaturalistAndroid:24276434) — 2 commits, 6 files.
  This is the part suitable for an upstream pull request:
  - [464f71a](https://github.com/AlanRockefeller/iNaturalistAndroid/commit/464f71ab) Prevent Add ID crashes after swiping through many observations
  - [2427643](https://github.com/AlanRockefeller/iNaturalistAndroid/commit/24276434) Release discarded photos and route ID results to the initiating observation
- [Fixes for long identification sessions](https://github.com/AlanRockefeller/iNaturalistAndroid/compare/3533faefd6786efe4cd9550e0731c68c68455d09...4b8d7f5f5a8a79fe83174f32f774a008c1b05c30) — 6 commits, 45 files, new in `v1.38.8-idtest.2`
- [Large genus crash, wrong times and photo resizing](https://github.com/AlanRockefeller/iNaturalistAndroid/compare/4b8d7f5f5a8a79fe83174f32f774a008c1b05c30...8c0f1cdd46b098a922626c118a7d35fcc006d94a) — 6 commits, 13 files, new in `v1.38.8-idtest.3`
- [Memory use on species pages, lost website edits, duplicate photos and uploads](https://github.com/AlanRockefeller/iNaturalistAndroid/compare/8c0f1cdd46b098a922626c118a7d35fcc006d94a...b69289be7bd5fc1641afda9c7b77854852e31c51) — 18 commits, 23 files, new in `v1.38.8-idtest.4`
- [One shared map for observation pages, so long sessions don't pile up threads](https://github.com/AlanRockefeller/iNaturalistAndroid/compare/b69289be7bd5fc1641afda9c7b77854852e31c51...3d4d0e638e2f737c9eaeb2befea6bc323cf9d3d0) — 5 commits, 5 files, new in `v1.38.8-idtest.5`
- [Everything else](https://github.com/AlanRockefeller/iNaturalistAndroid/compare/24276434...3533faefd6786efe4cd9550e0731c68c68455d09) — authentication (PKCE login), Google Maps, location services,
  time zones and independent builds.
- [All changes compared with official iNaturalist Android](https://github.com/inaturalist/iNaturalistAndroid/compare/952fd84b6cdfe59c1b0a7ffae9d6cdba24ef78e7...AlanRockefeller:iNaturalistAndroid:3d4d0e638e2f737c9eaeb2befea6bc323cf9d3d0) as of the
  `v1.38.8-idtest.5` release — 52 commits, 102 files.

Release APKs are built from this source. GitHub Actions builds them from the public code
using the [build workflow](.github/workflows/test-apk.yml), not on a personal computer. Each
build log records the APK's SHA-256. A download with the same hash is that build's output,
unchanged. Only the signing key and a restricted Google Maps key come from outside the
repository, and neither adds code. Each release explains how to check the hash and signature.

## Download the GitHub build

Open [Build iNat ID Test APK](https://github.com/AlanRockefeller/iNaturalistAndroid/actions/workflows/test-apk.yml),
select a successful run on `main`, and download the APK under **Artifacts** while signed in
to GitHub. The filename includes the first 12 characters of the source commit. The run
summary lists the APK's SHA-256. Artifacts expire after 30 days.

GitHub builds keep the dedicated signing certificate. Trusted main builds can use a
package- and certificate-restricted **Maps SDK for Android** key. Without it the grid,
coordinate entry and offline time zones still work, but base tiles require authorization.
Explore uses iNaturalist boundaries. The observation editor combines Android Geocoder
and iNaturalist area centers. Refine the point and accuracy before saving.

Photo imports use explicit EXIF offsets or an offline geographic lookup with Android’s
date-specific zone rules. Check uncertain clocks near borders or when GPS is absent.
Android Geocoder may send exact coordinates to the system provider, including private
locations. Read the [build, privacy and field test notes](docs/test-build.md).

Time zone boundaries © OpenStreetMap contributors and timezone-boundary-builder,
[ODbL 1.0](https://opendatacommons.org/licenses/odbl/1-0/). The derived database is
[available separately](iNaturalist/src/main/assets/zones.tzb).

The official app can stay installed. A locally signed copy of iNat ID Test uses a different
certificate, so Android cannot update it in place with a GitHub build. Protect unsynced
observations before changing installations.

## Testing the app

Install the **PKCE** build identified by `org.inaturalist.android.idtest`. Open **iNat ID Test**
and tap **Log In**. Verify the browser is on `www.inaturalist.org` before signing in.
The test app uses the live iNaturalist service. Any IDs you submit are real.

Please report the phone model, Android version, build commit, approximate number of
observations viewed and IDs submitted, and what happened when you tapped Add ID.
If a save seems to fail, check the observation on the website before retrying.
Remove private locations, account details and credentials from reports and screenshots.

## Original project

iNaturalistAndroid is an Android app for [iNaturalist.org](http://www.inaturalist.org). If you'd like to contribute code, please check out [Contributing Code to iNaturalist](https://github.com/inaturalist/inaturalist/blob/master/CONTRIBUTING.md) for general guidelines. If you'd like to contribute translations, please provide them through [our Crowdin project](https://crowdin.com/project/inaturalistios) (look for the `strings.xml` file to work on the Android app).

### Original package setup

1. Make sure you have the latest [Android Studio](https://developer.android.com/studio)
1. Download the iNaturalist source code and extract to a directory of your choosing
1. Go to `iNaturalist/src/main/res/values` and copy `config.example.xml` to `config.xml` (and change its values to match your GMaps, FB, etc. keys)
1. Go to `iNaturalist/` and copy `google-services.example.json` to `google-services.json`. This contains stub values that will allow the app to build but won't connect to Firebase or other Google Services.
1. From Android Studio: File -> Open -> Choose the root directory of the downloaded source code
1. Download and install [Android NDK](https://developer.android.com/ndk/downloads/index.html)
1. Make sure ANDROID_NDK_HOME environment variable points to the NDK root path.
1. If on Mac: Make sure the above env variable is passed to Android Studio's gradle system: https://stackoverflow.com/a/30128305/1233767
1. Clean & build
