<p align="center"><a href="https://shoalapps.github.io/"><img src="https://raw.githubusercontent.com/ShoalApps/shoalapps.github.io/main/assets/readme/shoal.svg" alt="Cuttle Apps - a Cuttle app, with the rest of the Cuttle family" width="100%"></a></p>

Cuttle Apps, formerly Shoal, installs and updates the [Cuttle](https://shoalapps.github.io) apps (CuttleNotes, CuttleTube and CuttleFeed) from
their GitHub releases, and keeps itself up to date too.

- **One place for every app**: what's installed, what's new, install, update, open or uninstall.
- **Silent updates with Shizuku or root**: once an hour it checks for new versions and installs them in
  the background. Without either, Android asks before each install, except that on Android 12 and
  later, apps it installed can update without asking.
- **Only the Cuttle apps**: every download is checked for the right package name and the Cuttle Apps
  release signature before anything installs it, so a tampered file is refused even with root.
- **Set up once**: a setup screen covers installing, battery optimisation, notifications and background updates.
- **One tap to update**: the notification and the home-screen widget can both start every update that's ready. Settings → Add the widget puts it on the home screen.
- **Keep a version**: hold any app on the version it's on while the others update.
- **Release channels**: Settings → Release channel picks Nightly (every build, the default), Beta (builds out for two days) or Stable (builds out for a week). Mark a GitHub release as a pre-release to keep it off Beta and Stable. A slower channel never downgrades; apps wait until it catches up.
- **Your data, your say**: each download's size is shown first, and downloads wait for Wi-Fi unless you agree to use mobile data, and can be cancelled part-way. If the connection drops, they carry on from where they stopped.
- **Update history**: Settings → Update history lists every install, update and failure on the phone, with builds, reasons and which ones the daily check did by itself.
- **Sign in once**: sign-ins can be shared with the other Cuttle apps on the phone.
- The other Cuttle apps' **Check for updates** opens Cuttle Apps.

## Getting it

Every push to `main` builds a signed release. Install `CuttleApps.apk` from the newest
[release](https://github.com/ShoalApps/shoal/releases/latest).

## Shevery (or Shizuku)

[Shevery](https://github.com/HmnDev-Tech/shevery) is recommended: a Material 3 fork of Shizuku with the same API, so it works the same way. Uninstall Shizuku before installing it (they conflict).


[Shizuku](https://shizuku.rikka.app) lets apps use system features without root. Start it (wireless
debugging on Android 11+, or adb), tap **Allow Shizuku** in Cuttle Apps, and updates become silent.
Shizuku's API is used under the Apache License 2.0.

## Licence

Free software under the **GNU General Public License v3.0 or later**.

## Privacy and legal

No ads, no tracking, nothing sent to us unless you agree to anonymous error reports. See the [privacy policy](https://shoalapps.github.io/privacy.html) and [legal notices](https://shoalapps.github.io/legal.html).

## Support

Cuttle Apps is free, open source and has no ads. If you'd like to help it keep going, you can [support Cuttle Apps on Liberapay](https://liberapay.com/ShoalApps).

## Release notes

Tap an app in Cuttle Apps and open **What's new** to read its GitHub release notes in place. Cuttle Apps shows the newest stable APK build first, with older entries from the recent releases behind **Show more history**. Before a release, put user-facing changes in `app/src/main/assets/whats-new.json`; `ci/release_notes.py` writes them to the GitHub release, or lists the commit titles if that file hasn't changed. Empty notes and standard install text display **Minor bug fixes**.

## App language

The apps follow Android's system language by default, with an App language picker in Settings and right-to-left layout support. Translations are bundled and work offline. Coverage varies: many phrases are automatically translated, community catalogues may be partial, and missing strings fall back to British English. See `tools/README.md` and `app/src/main/assets/i18n/coverage.json` for maintenance and actual coverage.

## How a release is made

The release build leaves out unused code (R8), so it's run before anyone gets it: `ci/smoke.py` installs that
same APK over the last release on an emulator, updates and installs CuttleNotes with it, and opens each screen.
Only then is it published. Pull requests get the same run; screenshots of the latest one are on the `ci-shots` branch.

An app's release can carry smaller APKs for one processor each, named after its main one, such as
`CuttleTube-arm64-v8a.apk`. Cuttle Apps downloads the one for the phone's processor, or else the full APK.
