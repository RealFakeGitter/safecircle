# SafeCircle self-hosted F-Droid repository

This folder is a complete, signed [F-Droid](https://f-droid.org/) repository served by GitHub Pages from `docs/` on `main`:

- **Repo URL:** `https://realfakegitter.github.io/safecircle/fdroid/repo`
- **Signing certificate SHA-256:** `F2:21:25:D9:78:ED:90:DB:A3:B6:46:06:E1:12:D1:7C:F8:96:16:9C:F9:2C:B1:56:EC:7D:E5:C7:17:0E:33:5E`
  (without colons: `F22125D978ED90DBA3B64606E112D17CF896169CF92CB156EC7DE5C7170E335E`)

The app is **not** in the official f-droid.org main repository: F-Droid requires an FSF/OSI-approved license that permits selling modified versions, while SafeCircle's license forbids charging for the app or any fork. A self-hosted repo works in the same clients (F-Droid, Droid-ify, Neo Store, …) without changing the license.

## Adding it in a client

1. F-Droid → **Settings → Repositories → Add repository** (or the equivalent in Droid-ify / Neo Store).
2. Paste `https://realfakegitter.github.io/safecircle/fdroid/repo`.
3. When the client shows the signing fingerprint, compare it with the SHA-256 above and confirm.
4. Refresh and install **SafeCircle** from the repo.

## Files in `repo/`

| File | Purpose |
| --- | --- |
| `index-v2.json`, `entry.json`, `entry.jar`, `diff/` | Modern signed index (F-Droid client 1.16+) |
| `index-v1.jar`, `index-v1.json`, `index.jar`, `index.xml` | Legacy signed index (older clients) |
| `icons/icon.png`, `index.png`, `index.html`, `index.css` | Repo icon and the human-readable repo page |
| `com.buddyapps.safecircle_<versionCode>.apk` | The signed release APK |
| `com.buddyapps.safecircle/en-US/` | Localized icon, phone screenshots and changelog text |

Current APK signing key (app key, separate from the repo key): certificate SHA-256 `3bba6fc991f7a9d1e2583a0727520f2619f074ca9469dad76eb29c1f43f8c2cf`. Repo metadata lists it as `preferredSigner`.

## Publishing a new release

The **repo signing key is not in git** — keep `safecircle-fdroid-repo.jks` and its `.pass` file in a safe place (if lost, nobody can push updates to this repo under the same identity; users would have to remove and re-add the repo). Only the maintainer holds it.

```bash
# 1. Build the APK as usual (see README) and update fastlane/ metadata + changelog:
#    fastlane/metadata/android/en-US/images/... , changelogs/<versionCode>.txt
# 2. Rebuild docs/fdroid/repo from the built APK:
SAFECIRCLE_REPO_KEYSTORE=/path/to/safecircle-fdroid-repo.jks \
FDROID_PYTHONPATH=/optional/pip/target/dir \
bash tools/update-fdroid-repo.sh build/app.apk
# 3. Review the diff, commit docs/fdroid/repo and push to main.
```

`tools/update-fdroid-repo.sh` needs `fdroidserver` (`pip install fdroidserver`), a JDK (`keytool`, `jarsigner`) and Python 3. It runs `fdroid update` in a scratch folder using the metadata in `fastlane/metadata/android/en-US/`, signs the index with the repo key, and copies the resulting `repo/` files here. GitHub Pages then serves them on the next push (Pages source: `main` branch, `/docs` folder).
