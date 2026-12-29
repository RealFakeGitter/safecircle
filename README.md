# SafeCircle

It honestly boggles my mind that no app like this already exists. the other day I was scrolling my favorite creators only to find that one specific person was offering a new website he created that he said was for "saftey" this site was to search for registered sex offenders. wow I thought. how wonderful. until I saw that writing on the wall "free trial, then $9.99 a month" after calling him out in the comments, he insisted that it was impossible to host something like this for free and that he absolutely had to make at least a tiny profit. Not long after that I got an alert on my phone from the app citizen. "registered sex offender in your area" I click it only to be met with a paywall to buy premium to find out who it is. It is absolutely wrong to prey on people's fear to earn a profit. this app not only let's you search for sex offenders in your area but will also alert you when they are nearby, let you search other areas and even some limited searches outside of the U.S. you can also use it to do research on anybody's name. I have one more rule, you are explicitly forbidden to ever charge for this app. You can and you should fork it improve it and spread it far and wide as long as it's FREE 

**Free community-safety app for Android — see public sex offender registry information in one place, and never pay for safety.**

[![Latest release](https://img.shields.io/github/v/release/RealFakeGitter/safecircle?style=flat-square&color=14B8A6)](../../releases/latest)
[![License: free to fork, never for sale](https://img.shields.io/badge/license-free%20to%20fork%2C%20never%20for%20sale-F59E0B?style=flat-square)](LICENSE)
[![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=flat-square&logo=android&logoColor=white)](#install)
[![Obtainium ready](https://img.shields.io/badge/Obtainium-ready-14B8A6?style=flat-square)](#install)
[![F-Droid repo](https://img.shields.io/badge/F--Droid-self--hosted%20repo-0F766E?style=flat-square)](#install)

SafeCircle is a small, dependency-free Android app (plain Java, Android framework only — no Gradle, no AndroidX, no ads, no accounts, no tracking). It searches official public registries, shows registered locations on a map, can alert you when registered addresses are near your phone, and helps you find news, court records and international registry information.

## Screenshots

| Search official NSOPW records | Details with offense & conviction summary | Official record opens inside the app |
| --- | --- | --- |
| [![Search results listing a registry match with photo, age and address](docs/screenshots/01_search_results.jpg)](docs/screenshots/01_search_results.jpg) | [![Detail screen with offense summary, registered location and aliases](docs/screenshots/02_record_details_summary.jpg)](docs/screenshots/02_record_details_summary.jpg) | [![Official state registry page shown in SafeCircle's built-in viewer](docs/screenshots/03_official_record_in_app.jpg)](docs/screenshots/03_official_record_in_app.jpg) |

| Dark map of registered locations | Optional proximity alerts | UK, Nigeria & world registries |
| --- | --- | --- |
| [![Dark map with a registered residence marker and legend](docs/screenshots/04_dark_map.jpg)](docs/screenshots/04_dark_map.jpg) | [![Proximity alert radius and status screen](docs/screenshots/05_proximity_alerts.jpg)](docs/screenshots/05_proximity_alerts.jpg) | [![World tab with UK and Nigeria registry search](docs/screenshots/06_world_registries.jpg)](docs/screenshots/06_world_registries.jpg) |

## Never for sale — free to fork

SafeCircle is **100% free** and **must stay that way**.

- **Anyone is free — and encouraged — to fork this app**, study it, change it, translate it, improve it, and share their fork.
- **It is explicitly forbidden to charge a single cent for it**, or for any fork, modified version, or feature of it. No price tags, no paywalls, no subscriptions, no in-app purchases, no paid bundles.
- **Because no one should pay for safety.**

Every fork and derivative work must stay free of charge and keep the same terms. See [`LICENSE`](LICENSE) for the full, binding text. Free to fork, never for sale.

## Features

| Tab | What it does |
| --- | --- |
| **Search** | Searches the official U.S. Department of Justice national registry (NSOPW) by first name, last name, state/territory/tribe and optional city. Results include photos when the reporting registry provides them, date of birth, age, aliases, registered locations and a link to the official record. Your last search is kept on the phone, so results are still there if the app restarts. |
| **Map** | Scans registered addresses within 1, 2 or 3 miles of a city, ZIP, coordinates, or your location. Markers distinguish registered residences from other registered locations; tapping a dot shows a popup with the person's photo thumbnail, address and a button to open the official record. |
| **Alerts** | Optional proximity alerts while the phone has location: checks in the background about every 1–2 minutes and notifies you of registered addresses within your chosen radius. No location history is kept. |
| **Research** | Finds recent news headlines for a name (Google News RSS) and opens public court-record and web searches (CourtListener, Google News, Google) in your browser. |
| **World** | Searchable **UK** community records (offenders.org.uk — third-party, compiled from news reports) and **Nigeria**'s official NAPTIP sexual offender database (NSOD), plus one-tap links to other countries' public registers and official checks. |

### Offense summaries and in-app official records

- **Offense & conviction summary.** When you open a person, SafeCircle reads that person's official state registry page once, right then, and shows the offense, statute/code, conviction date, county, victim age and other details the registry publishes, in a readable card with a tier/classification pill where the state lists one.
- **Official records open inside the app.** Tapping "Official record" opens the state registry page in a built-in dark viewer, so your search and results are still there when you come back. A browser button is always one tap away.
- **Some states can't be summarized.** Registries that require a CAPTCHA, show a terms page first, or build pages purely with JavaScript can't be read automatically; the app says so plainly and lets you open the full record in the in-app viewer instead.
- **Polite by design.** Pages are fetched only when you open a person (at most two requests for that record), never in the background, never crawled, and only a small in-memory cache of recently viewed summaries is kept.

The whole app is **natively dark**, from the ground up.

## Your privacy

- No account, no sign-up, no analytics, no crash reporting, no ads, no third-party tracking SDKs.
- Searches go directly from your device to the official/selected source. SafeCircle has no server of its own.
- Photos are cached on the device to avoid repeat downloads. Alert locations are not stored as history.
- Your last search (the names you typed and the results shown) is saved only in the app's private storage on your phone so it survives closing the app. You can clear it any time from Android's app storage settings.
- Offense summaries are read from the official state registry page when you open a person and are not uploaded anywhere or saved by SafeCircle. A few registries only publish over plain HTTP; those hosts alone are allowed cleartext traffic by the app's network security config.
- SafeCircle asks for: Internet; optional Location (for nearby scans and alerts); optional Notifications and a foreground location service (only while alerts are on).

## Data sources and disclaimers

SafeCircle is an **independent project**. It is not affiliated with, endorsed by, or operated by the U.S. Department of Justice, NSOPW, any state or tribal registry, NAPTIP, offenders.org.uk, or any government.

- **United States — NSOPW (official).** Data comes from the U.S. Department of Justice national registry and participating state, territorial and tribal registries. It can be delayed, incomplete, or incorrect; always confirm on the [official record](https://www.nsopw.gov/).
- **Offense & conviction summaries.** These are read from the linked official state registry record at the moment you open a person. Supported registries include TX, GA, MI, VA, PA, MS, NC, MO, NE, WV, KY, CA, ID, NH, KS and DC; results reflect whatever that page shows at that moment and may be changed or removed by the registry. States whose pages need a CAPTCHA, agreement click, or JavaScript-only viewer are not summarized — open the official record in the app instead.
- **United Kingdom — offenders.org.uk (third-party).** The UK has **no public sex offender register**. The UK records in the World tab come from [offenders.org.uk](https://offenders.org.uk/), an independent community database compiled from news reports and **not** a police register. Treat every UK record as unverified and check the linked source article. Official UK routes are [Sarah's Law (police disclosure)](https://www.gov.uk/guidance/find-out-if-a-person-has-a-record-for-child-sexual-offences) and [DBS checks](https://www.gov.uk/find-out-dbs-check).
- **Nigeria — NAPTIP NSOD (official).** Lists convicted cases only; the same person may appear more than once and most records have no photo. Verify on the [official register](https://nsod.naptip.gov.ng/).
- **Other countries.** The World tab links to official registers such as South Korea's Sex Offender Notification e, Poland's Register of Sexual Offence Perpetrators, the Maldives Child Sex Offender Registry, and Manitoba's notification program, as well as help lines (Stop It Now, NSPCC, CyberTipline). These pages are run by their respective operators and open in your device browser.
- **News and courts.** Headlines come from Google News; court records come from CourtListener; other searches open Google or the source site. Those services are third-party and outside SafeCircle's control.

### Responsible use

- Same-name matches are common. Use age, middle name, location and dates to tell people apart.
- Registry data can be delayed, incomplete, or wrong. Verify at the source before relying on anything.
- Alerts are not real-time tracking and are not a guarantee of safety; only registries that supply map coordinates can be scanned.
- This information is for personal and community safety only. **Never** use it to harass, threaten, stalk, intimidate, or retaliate against anyone.
- In an emergency, call your local emergency number (911 in the U.S., 112 in Nigeria, 999 in the UK).

## Install

Android 8.0 (API 26) or newer is required. There are three ways to install — pick whichever you like.

### 1. Direct APK (GitHub Releases)

1. Open the [Releases](../../releases/latest) page and download the latest `SafeCircle-<version>.apk` (SHA-256 checksums are in `SHA256SUMS.txt`).
2. On your Android phone, open the downloaded APK and allow installation from that source when Android asks.
3. The APK is signed; updates require the same signing key and a higher version code.

### 2. Obtainium (automatic updates straight from GitHub Releases)

[Obtainium](https://github.com/ImranR98/Obtainium) installs apps directly from their releases pages and notifies you when a new version is out — no app store or account needed.

[![Get it on Obtainium](docs/assets/obtainium-badge.png)](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22com.buddyapps.safecircle%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FRealFakeGitter%2Fsafecircle%22%2C%22author%22%3A%22RealFakeGitter%22%2C%22name%22%3A%22SafeCircle%22%7D)

- On your phone, tap the badge above (or open <https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22com.buddyapps.safecircle%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FRealFakeGitter%2Fsafecircle%22%2C%22author%22%3A%22RealFakeGitter%22%2C%22name%22%3A%22SafeCircle%22%7D>) to add SafeCircle to Obtainium in one tap. If Obtainium isn't installed yet, the page offers a link to get it.
- Or in Obtainium tap **Add App**, pick GitHub and paste `https://github.com/RealFakeGitter/safecircle`. Every release is tagged `v<version>` with the signed `SafeCircle-<version>.apk` attached, and Obtainium updates the app when a newer release appears.

### 3. F-Droid-compatible repository (self-hosted, signed)

SafeCircle is **not** in the official f-droid.org main repository: F-Droid's rules require an FSF/OSI-approved license that allows selling modified versions, and SafeCircle forbids charging for the app or any fork. Instead there is a self-hosted, signed F-Droid repository that works in F-Droid, Droid-ify, Neo Store and other F-Droid clients:

- **Repo URL:** `https://realfakegitter.github.io/safecircle/fdroid/repo`
- **Signing certificate fingerprint (SHA-256):** `F2:21:25:D9:78:ED:90:DB:A3:B6:46:06:E1:12:D1:7C:F8:96:16:9C:F9:2C:B1:56:EC:7D:E5:C7:17:0E:33:5E`

In F-Droid open **Settings → Repositories → Add repository**, paste the URL, refresh, install **SafeCircle**, and confirm the fingerprint above when the client asks. The repository lives in [`docs/fdroid/repo`](docs/fdroid/repo) and is built with `tools/update-fdroid-repo.sh`; see [`docs/fdroid/README.md`](docs/fdroid/README.md) for details.

There is also a small landing page with the download buttons at <https://realfakegitter.github.io/safecircle/>.

The app has no dependencies outside the Android framework and bundles Leaflet (BSD-2-Clause) for the map. Map tiles and geocoding come from OpenStreetMap / your device's geocoder.

## Build from source

Requirements: JDK (`javac`), Android SDK build-tools (`aapt2`, `d8`, `apksigner`) and an Android platform `android.jar` (API 36 used by this project). No Gradle is needed.

```bash
# Point SDK_JAR at your Android platform android.jar, and KEYDIR at the folder
# that holds (or will hold) the signing key apps.jks and its password file.
SDK_JAR=/path/to/android-sdk/platforms/android-36/android.jar \
KEYDIR=$HOME/safecircle-keys \
bash tools/build-apk.sh .
# Output: build/app.apk (signed)
```

`tools/build-apk.sh` compiles resources with `aapt2`, Java with `javac`, dexes with `d8`, packages and aligns the APK, then signs and verifies it with `apksigner`. If `$KEYDIR/apps.jks` does not exist it generates one. Keep your own key safe: forks signed with a different key cannot update the official APK and must be installed separately.

### Project layout

```
AndroidManifest.xml        Plain framework manifest (package com.buddyapps.safecircle)
app.properties             versionCode, versionName, minSdk
java/com/buddyapps/safecircle/
  MainActivity.java        5-tab dark shell + hidden NSOPW WebView engine
  SearchTab.java           NSOPW name search + results (last search saved on device)
  DetailActivity.java      Full record, offense summary, locations, photo, official record
  RecordActivity.java      In-app dark WebView for official state registry pages
  RecordFetcher.java       One-at-a-time fetch of the opened state record page
  RecordParser.java        Pure-Java parsers for official state registry record pages
  RecordSummary.java       Offense & conviction summary model
  MapTab.java              Leaflet map + radius scan results
  AlertsTab.java           Proximity alert setup and status
  MonitorService.java      Foreground location monitor service
  ResearchTab.java         Google News RSS + court/web search links
  WorldTab.java            UK, Nigeria and international links
  WorldRegistry.java       Direct fetchers/parsers for UK & Nigeria
  Registry.java            NSOPW models and parser
  NsopwEngine.java         Hidden WebView bridge (NSOPW API client)
  PhotoLoader.java         Memory + disk photo cache
  NewsClient.java          Google News RSS client
  LocationHelper.java      Location helper
  ApiClock.java            Shared 20 s API rate-limit gate
  Ui.java                  Dark palette and view helpers
assets/                    Leaflet + map.html (dark map style & popups)
res/                       Theme, icons, launcher icon, network security config
fastlane/metadata/android/en-US/  Store listing metadata: short & full description, icon, phone screenshots, changelogs
docs/                      Landing page (index.html), screenshots, Obtainium badge and the self-hosted F-Droid repo served by GitHub Pages
tools/build-apk.sh         Build + sign script (curl-free, Gradle-free)
tools/update-fdroid-repo.sh  Rebuild and sign the self-hosted F-Droid repo in docs/fdroid/repo
```

## Forking and contributing

Fork it, translate it, improve it, add other countries' official sources, fix bugs, and send pull requests. The only rule that matters: **keep it free — never charge for it, in whole or in part**. By using, copying, or contributing to this project you agree to the [`LICENSE`](LICENSE). Forks are independent and must not claim endorsement by SafeCircle or the original authors.

Find it useful? Share the [landing page](https://realfakegitter.github.io/safecircle/) or the [latest release](../../releases/latest) with your community — as long as nobody has to pay for it.

## License

[SafeCircle Free Safety License 1.0](LICENSE) — free to use, fork, modify and share; **never for sale**. Because no one should pay for safety.
