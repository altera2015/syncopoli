Syncopoli++
===========

Syncopoli++ syncs folders between an Android phone and a computer you run, such as a home server
or NAS, using **rsync** over SSH or to an rsync daemon. Typical use: copy your camera roll to the
server every night, or keep a folder of documents from the server on the phone.

It is a modernised fork of [Syncopoli](https://gitlab.com/fengshaun/syncopoli) by Ashkan Moradi,
with a new interface, live progress and a guided setup. Runs on Android 8 and later.

<p>
  <img src="docs/screenshots/progress.png" width="200" alt="Home screen during a sync, showing progress, speed and time left">
  <img src="docs/screenshots/folder-browser.png" width="200" alt="Choosing a destination folder on the server">
  <img src="docs/screenshots/new-server.png" width="200" alt="Confirming a new server's fingerprint">
  <img src="docs/screenshots/server-changed.png" width="200" alt="Warning that the server's key has changed">
</p>

Features
--------
* **Live progress**: percentage, speed, time left and files sent, in the app and in a notification
  with a Cancel button.
* **Errors in plain English**: a failed sync says what went wrong and what to do (login refused,
  server unreachable, out of space...). The full rsync log is one tap away.
* **Guided setup**: on first start the app asks for the server, port, username and login one step at
  a time.
* **Server folder browser**: pick folders on the server instead of typing paths.
* **Your usual SSH key works**: OpenSSH and PEM keys (ed25519, ECDSA, RSA) are converted on import.
* **Clear server checks**: a new server shows its fingerprint so you can confirm it once. If the
  server's key changes later, a red warning blocks syncing until you decide.
* **Automatic syncs** every few hours, optionally only on Wi-Fi, on specific networks or while
  charging. Long syncs keep running in the background.
* **History** of each profile's runs.
* **Imports classic Syncopoli exports**, so your server settings and profiles carry over (see
  [Moving from Syncopoli](#moving-from-syncopoli)).
* Passwords are stored encrypted. Settings can be exported and imported.
* In English, Czech, Dutch, French, German, Italian, Japanese, Portuguese, Russian, Spanish and
  Ukrainian. It follows the phone's language; on Android 13 and later you can also pick one for
  this app alone, in Android's settings under *Apps → Syncopoli++ → Language*.

Install
-------
Download the APK from the [Releases](https://github.com/altera2015/syncopoli/releases) page and open
it on the phone. It installs as `org.amoradi.syncopoli.fork`, so it can sit next to the original app.
Until the first release is published, build the APK yourself (see [Development](#development)).

Getting started
---------------
1. **Prepare the server.** Any Linux machine with `rsync` installed works.
   * *SSH (recommended).* On your computer, create a key with `ssh-keygen -t ed25519`, and append
     the `.pub` file to `~/.ssh/authorized_keys` on the server. Copy the private key (the file
     without `.pub`) to the phone. Keys with a passphrase aren't supported.
   * *rsync daemon.* Set up modules in `rsyncd.conf`. Destinations then start with a module name,
     like `photos/Phone`. The daemon protocol isn't encrypted, so use it only on a network you trust.
2. **Set up the server in the app.** Tap *Set up* on the home screen and follow the steps. For SSH,
   choose *Import key* and pick the private key file.
3. **Confirm the server.** The first time, the app shows the server's fingerprint. Compare it on the
   server with:

       ssh-keygen -l -f /etc/ssh/ssh_host_ed25519_key.pub

   If they match, tap *Trust*.
4. **Add a profile** with **+**: choose the folders on the phone, then *Browse server* to pick
   where they go. Use *Server → phone* to copy the other way.
5. Tap **Sync now**. After that, profiles also sync automatically at the interval set in Settings.

The app also asks for access to all files, which rsync needs to read and write your folders. It
suggests turning on notifications and letting syncs run in the background; you can skip both.

**Tips**
* A source path ending in `/` copies the folder's contents; without it, the folder itself is copied.
* Extra rsync options can be set for all profiles in Settings, or per profile.
* "Run as root" (Settings) can sync folders apps can't normally read. It only appears on a rooted
  phone, when the app finds `su` (as Magisk installs it).
* Other apps, such as Tasker, can start a profile by sending the broadcast
  `org.amoradi.syncopoli.SYNC_PROFILE` with the extra `profile_name`.

Moving from Syncopoli
---------------------
Syncopoli++ reads the export files of the classic Syncopoli app, so you don't have to set
everything up again:

1. In the classic app, export your settings to a file.
2. In Syncopoli++, open *Settings → Import settings* and pick that file.

This brings over the server, username, rsync options, sync schedule and all profiles. Passwords in
the file are stored encrypted. Import your private key again under *Settings*, since the new app
keeps its own copy and can't use the classic app's key file, and confirm the server's fingerprint
once. Both apps can stay installed side by
side, and Syncopoli++ exports can be read by the classic app too.

Security
--------
* Passwords are encrypted with a key held in the Android Keystore. Settings exports leave them
  out. Still, a key is safer than a password.
* The imported private key is kept in the app's private storage, readable only by the app, but it
  isn't encrypted beyond Android's own storage encryption. Use a key only for this purpose, so
  you can remove it from the server's `authorized_keys` if the phone is lost.
* Trusting a server saves exactly the key whose fingerprint you were shown.
* Server addresses, usernames and paths are checked, so they can't be read as rsync or ssh options.
* The bundled rsync 3.5.2 and Dropbear 2026.95 are built from the official releases, with
  their security fixes.
* An import can't switch on "Run as root". After an import, the app tells you which server it now
  points to.

Development
-----------
Needs the Android SDK, NDK 29 and JDK 21. The bundled rsync 3.5.2 and Dropbear 2026.95 are
downloaded from their official releases, checked and cross-compiled during the build (see
[`native/`](native/README.md)).

    ./gradlew assembleDebug                # build app/build/outputs/apk/debug/app-debug.apk
    ./gradlew testDebugUnitTest lintDebug  # unit tests and lint; a few seconds, no phone needed

GitHub Actions runs the tests and lint on every pull request. Only pushing a tag
such as `v1.0.0` (matching `versionName` in `app/build.gradle.kts`) builds a release and attaches the
APK. To sign it, set the repository secrets `RELEASE_KEYSTORE_BASE64`, `RELEASE_KEYSTORE_PASSWORD`,
`RELEASE_KEY_ALIAS` and `RELEASE_KEY_PASSWORD`. Without them, the release gets an unsigned APK.

The store listing (title, descriptions, icon, screenshots) is in
[`fastlane/metadata/android/`](fastlane/metadata/android), the layout F-Droid and fastlane read. For
each release, add `en-US/changelogs/<versionCode>.txt` (at most 500 characters).

Translations
------------
The translations are machine-made (by Claude) and still need checking by native speakers: every
language except German and Dutch, which the maintainer reviews, is marked *needs human review* at
the top of its files in `app/src/main/res/values-<language>/`. Corrections are very welcome as pull
requests. New text goes in `app/src/main/res/values/strings_*.xml`; `./gradlew testDebugUnitTest`
checks that every language has all strings, with the same placeholders and the plural forms the
language needs.

Credits and license
-------------------
Based on [Syncopoli](https://gitlab.com/fengshaun/syncopoli) by Ashkan Moradi and its contributors
and translators. Licensed under the GPL v3 (see `LICENSE`). The icon is based on the original by
Armin Moradi, under CC BY-SA 4.0 (see `LICENSE.icons`).
