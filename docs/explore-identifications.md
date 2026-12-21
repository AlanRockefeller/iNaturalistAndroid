# Explore identification crash

## Symptoms and evidence

Long sessions in Explore can return the user to the search results when they open
Add ID. Related reports include the [Suggest ID loop](https://forum.inaturalist.org/t/52506),
[profiling observations](https://forum.inaturalist.org/t/81587/6) and
[lag while swiping](https://forum.inaturalist.org/t/82266/9). These symptoms can have
different causes. The specific crash reproduced here occurred before submitting an ID.

The test used a Samsung Galaxy S24 Ultra (SM-S928U1) and a side-by-side build based on
[Classic 1.38.8](https://github.com/inaturalist/iNaturalistAndroid/tree/952fd84b).
The first run already included the photo, listener and identification handling changes.
It still crashed at observation 46. Android restarted the process and restored Explore.

```text
android.os.TransactionTooLargeException: data parcel size 597764 bytes
android:viewHierarchyState [size=545832]
  android:views [size=545780]
    0x7f0902fb [size=545260]
```

The failing APK mapped that resource ID to `id/pager`. The exception occurred in
`PendingTransactionActions$StopInfo.run` as Android stopped the viewer. Android's
[Binder buffer is shared](https://developer.android.com/reference/android/os/TransactionTooLargeException),
so the failure point varies across devices and sessions.

## Why the pager fix works

[ObservationViewerSlider](../iNaturalist/src/main/java/org/inaturalist/android/ObservationViewerSlider.java)
uses AndroidX Fragment 1.5.4. Its `FragmentStatePagerAdapter` saves snapshots for previously
visited pages under the internal bundle key `states`. Opening another activity sends this
accumulated history across Binder. The [isolated change](https://github.com/AlanRockefeller/iNaturalistAndroid/commit/464f71ab)
removes that array from the outgoing bundle while retaining live fragment references.
ViewPager saves its position separately. After recreation, a discarded page can lose local UI
state such as scroll position. Revisit this implementation when changing AndroidX versions.
The fix bounds the saved history sent to Android. It does not empty the adapter's in-memory cache.

## Galaxy retest

A local measurement in the viewer called `super.onSaveInstanceState(out)`, wrote `out` to
an Android Parcel and recorded its `dataSize()` and the pager position. The table uses
one-based observation numbers. The original measurement came from the crash report.
The retest values measure the saved bundle and exclude Binder transaction overhead.
The temporary measurement code is absent from the distributed build.

| Observation | Saved bytes after patch | ID confirmation |
| ---: | ---: | --- |
| 5 | 53,396 | Opened and canceled |
| 24 | 53,160 | Opened and canceled |
| 46 | 53,192 | Opened and canceled |
| 52 | 53,004 | Opened and canceled |
| 72 | 53,448 | Opened and canceled |
| 92 | 53,220 | Opened and canceled |
| 112 | 53,612 | Opened and canceled |

The retest completed in one process. Total process PSS rose from about 737 MiB at
observation 5 to 937 MiB near observation 112, then fell to 765 MiB six seconds after leaving.
Heap growth and failed saves after a crash remain separate areas for testing.

## Reproduce and check for regressions

1. Sign in, open Explore, and choose grid results for a search with at least 120 observations.
2. Open the first observation. Swipe horizontally outside the photo carousel. Count
   observations, since swiping a photo can leave the observation unchanged.
3. Every 10–20 observations open the middle activity tab, scroll to Add ID, select
   a suggestion and cancel on the confirmation screen. Repeat past 100 observations.
4. Check that Back returns to the same observation and the viewer stays in the same process.
   Check again after a screen recreation, including returning from an outstanding ID request.
5. Separately, when making a genuine identification, verify it appears exactly once on the
   intended observation on the website. Check an interrupted request before retrying.

For a local diagnostic run, compare the PID and memory samples and filter the crash log.

```sh
adb shell pidof org.inaturalist.android.idtest
adb shell dumpsys meminfo org.inaturalist.android.idtest
adb logcat -b crash -d | grep -E 'TransactionTooLargeException|android:viewHierarchyState'
```

## Other changes on main

- [Media and ID handling](https://github.com/AlanRockefeller/iNaturalistAndroid/commit/24276434)
  clears Glide targets and zoom listeners, releases pager resources, and delivers observation
  details in local broadcasts instead of retaining every response in the application map.
  The initiating fragment handles ID results. An unconfirmed submission shows a warning.
- [Places](https://github.com/AlanRockefeller/iNaturalistAndroid/commit/82ac7960)
  uses Places API (New) and requests details once for the selected prediction.
- [Test build](test-build.md) separates the Android package and uses browser authorization.
  Google map tiles and browser login were verified on the Galaxy. Places autocomplete,
  automatic time zone lookup and a long session of real submissions still need verification.
