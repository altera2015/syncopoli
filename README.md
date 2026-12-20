Syncopoli++
===========

Syncopoli++ is a fork of [Syncopoli](https://gitlab.com/fengshaun/syncopoli) by Ashkan Moradi, updated for current
Android (tested on Android 17). It still uses rsync, over SSH or to an rsync daemon, with the same
bundled rsync 3.1.1 and Dropbear SSH client.

What changed
------------
* **Live progress**: percentage, bytes, speed, time left, files sent and the current file, in the app
  and in a notification with a Cancel button. Comes from rsync's `--info=progress2` output.
* **Plain-English errors**: failures name the cause and what to do (login refused, host key not
  trusted, server unreachable...), with the full log one tap away.
* **New UI** in Jetpack Compose and Material 3, with run history per profile.
* **Guided setup**: on first start the app explains what it needs and asks for the server, port,
  username and login one step at a time.
* **Server folder browser**: pick destination (or, for downloads, source) folders on the server
  instead of typing paths. It works over SSH and for rsync daemon modules, and can name a new folder.
* **Normal SSH keys work**: keys from `ssh-keygen` are converted on import (Dropbear only reads its
  own format), with clear messages for a `.pub` file or a key with a passphrase.
* **Clear host key checks**: a new server shows its fingerprint to confirm once; a server whose key
  changed gets a red warning with the old and new fingerprints, and syncing stays blocked until you
  decide.
* **Reliable background syncs**: WorkManager with a foreground service, so long syncs aren't stopped
  after 10 minutes. Automatic syncs check the server is reachable first and say why they skipped.
* **Runs on modern Android**: rsync and ssh are packaged as native libraries, the only place Android
  10+ allows an app to execute programs from.
* Fixes: "charger only" works without "Wi-Fi only", network-name checks get the permission they
  need, profile names may contain quotes, and server paths with spaces work over SSH
  (`--protect-args`; a leading `~/` is read as the home folder).

Installs as `org.amoradi.syncopoli.fork`, next to the original. Settings exports are compatible both
ways: Export in the original app, Import in this one.

Setting up a server
-------------------
Any Linux machine with rsync works. For SSH (recommended), create a key on your computer with
`ssh-keygen -t ed25519`, append the `.pub` file to `~/.ssh/authorized_keys` on the server, and copy
the private key (the file without `.pub`) to the phone to import it in Settings. The app converts
OpenSSH and PEM keys (ed25519, ECDSA, RSA) to the format the bundled Dropbear client reads; keys with
a passphrase aren't supported. When the app first connects it shows the server's SHA-1 fingerprint;
compare it on the server with:

    ssh-keygen -l -E sha1 -f /etc/ssh/ssh_host_ed25519_key.pub

For an rsync daemon, set the protocol to "rsync daemon" and start destinations with the module name.

Other apps (Tasker, for example) can start a sync with the broadcast
`org.amoradi.syncopoli.SYNC_PROFILE` and the extra `profile_name`. Such syncs follow the "Wi-Fi only",
network name and "charger only" settings.

Security notes
--------------
* The SSH and rsync passwords are stored encrypted (AES-GCM) with a key held in the Android
  Keystore, so the settings file alone doesn't reveal them. Passwords saved by older versions are
  encrypted on first start. A private key is still safer than a password.
* Settings exports leave out the SSH and rsync passwords; re-enter them after importing. Imports
  can't switch on "Run as root", and after an import the app names the server it now points to.
* Trusting a server only saves the exact key whose fingerprint you were shown.
* Server addresses and usernames are checked before they reach ssh or rsync, and paths are passed
  so that they can't be read as options or, with "Run as root", as shell commands.
* The rsync daemon protocol doesn't authenticate the server; prefer SSH outside a trusted network.

Building
--------
Needs the Android SDK and NDK 29 (`sdk.dir` in `local.properties`) and JDK 21, which Gradle can
download itself.

    git submodule update --init
    ./gradlew assembleDebug

Tests
-----
The unit tests run on the JVM in a few seconds and need neither a phone nor the NDK:

    ./gradlew testDebugUnitTest            # unit tests
    ./gradlew testDebugUnitTest lintDebug  # what CI checks on every pull request

They cover rsync output parsing, command building and argument safety, error explanations,
host key checks, password encryption and migration, settings import/export, profile storage,
progress tracking, the server folder browser's path handling and formatting. Reports are in
`app/build/reports/tests/`.

GitHub Actions (`.github/workflows/ci.yml`) runs the tests and lint on every pull request and
push to master, and in parallel builds the debug APK (with the native tools) and attaches it to
the run. The release workflow runs the same tests and lint before building a release APK.

Releases
--------
Pushing a tag like `v1.0.0` runs `.github/workflows/release.yml`, which builds the APK and attaches it
to a GitHub release. The tag must match `versionName` in `app/build.gradle.kts`. To sign the APK, add
the repository secrets `RELEASE_KEYSTORE_BASE64` (`base64 -w0 release.jks`),
`RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS` and `RELEASE_KEY_PASSWORD`; without them the release
gets an unsigned APK. Keep the keystore safe: updates only install over an APK signed with the same key.

Original README
===============

Syncopoli - Rsync for Android
=============================

[<img src="https://f-droid.org/badge/get-it-on.png" alt="Get it on F-Droid" height="60">](https://f-droid.org/app/org.amoradi.syncopoli)

*NOTE*: Starting v0.5, you _must_ press "Verify Connection" in settings and verify that your host's fingerprint matches before you can sync.

Permissions
-----------
* `READ_EXTERNAL_STORAGE`: for local to remote syncs.
* `WRITE_EXTERNAL_STORAGE`: for remote to local syncs.
* `READ_SYNC_SETTINGS`, `WRITE_SYNC_SETTINGS`: to set up automatic sync.
* `INTERNET`: rsync needs network access.
* `ACCESS_WIFI_STATE`: get wifi SSID for `Wifi only` setting.
* `ACCESS_COARSE_LOCATION`: unfortunately, Android 8.1+ now mandates this permission AND enabling location services for apps to get the SSID. So, if you are running Android 8.1 and above and want your profiles to sync only when you're connected to a specific SSID, this permission AND enabling location services is required.
* `GET_ACCOUNTS`: Needed to register a handle in the account sync service to periodically run rsync

Global Options
--------------
* Protocol - Rsync or SSH
* Server address - The IP address of your server
* Port - Port where rsync or ssh daemon is listening
* User - This should be your rsync user or ssh user (depending on protocol)
* Trust host fingerprint - verify the fingerprint of the host you're connecting to
* Clear trusted hosts - clear all fingerprints that were previously trusted

* Additional Options - Any additional options you want to give rsync. This is applied to all sync profiles.
* Private Key File - Should be your dropbear-compatible ssh key (see below)
* Rsync Password - password used to authenticate with the Rsync daemon
* SSH Password - password used to authenticate using ssh protocol
* Frequency - How often you want to run all the sync profiles (in hours)
* Wifi only - whether to sync over wifi only
* Charger only - whether to sync only if phone is charging
* SSIDs to sync - sync only when connected to the specified SSIDs, e.g. mynetwork;yournetwork;somenetwork
* Run as root - This allows syncing directories that are normally not accessible. Requires `su` binary (see below).

Profile Options
---------------
* Direction - `local` means phone, `remote` means whatever server is on the internet side
* Profile name - This is for your own recognition, set it to whatever you like
* Origin - The source directory/file
* Destination - The destination directory
* Additional Options - Set additional rsync options if this profile needs additional options

SSH Key
-------
Syncopoli requires a dropbear-compatible ssh key. You can use `dropbearconvert` to convert your openssh key to dropbear key.

Root requirement
----------------
Syncopoli requires a compatible `su` binary to be present on the system which preserves environment variables. The only compatible `su` binary I've found so far is from MagiskSU which carries over environment variables with `--preserve-environment`. Unfortunately, LineageOS's `addonsu` doesn't respect environment variables and can't be used with Syncopoli. Busybox on android doesn't provide a `su` binary.

External binaries
-----------------
`rsync` and `ssh` (dropbear ssh) binaries are built from source on f-droid servers. Cloning this project will include ALL sources used (and their modifications).

Interoperability
----------------
As of a01af010, syncopoli can receive broadcast intents from other applications and runs the specified sync service. The application needs to know the name of the sync profile to run. Approximately, the code would look like:

```java
Intent intent = new Intent();
intent.setAction("org.amoradi.syncopoli.SYNC_PROFILE");
intent.putExtra("profile_name", "my profile name");
sendBroadcast(intent);
```

The following intents are supported (may expand in the future) (merge requests welcome):

```
org.amoradi.syncopoli.SYNC_PROFILE
```

I expect the user of your application will set the profile name as has been setup in syncopoli.

Building
--------
See `app/build.gradle` for dependencies (requires android `sdk` and `ndk`, make sure to properly set up both).

```
$ git clone --recursive # clones sources for rsync and ssh
$ gradle assembleRelease
```

You have to have `gradle` installed. See [gradle.org](https://gradle.org) or your local fresh repo.

See ./gitlab-ci.yml for a reproducible build with build dependencies.

How to get the latest debug build
---------------------------------
`gitlab.com/fengshaun/syncopoli` -> CI/CD -> Pipelines -> on the right side, download artifacts. There is a file name apk-debug.apk.

How to install apk
------------------
`adb install <apk>`

How to get logcat output for bug report
---------------------------------------
Run syncopoli on your phone, then run the following commands:
```
# to get the pid of syncopoli
$ adb shell "pidof org.amoradi.syncopoli"
# to get the logcat for syncopoli
$ adb logcat --pid=<the number you got from above command>
```

Paste the output in the bug report

FAQ
---

Q: Syncopoli fails! I get: "ssh: Exited: String too long"!

A: Syncopoli needs an ssh key in dropbear format. See "SSH Key" section above.

Q: How do I use this...thing?

A: Set your global options by going to `settings` (see `Global Options` above), then press the plus button to create individual profiles. The play button on top bar runs all sync tasks. Hold your finger over each profile to edit/delete them.

Q: Typing paths is tedious.

A: I know. It's in the works.

Credits
=======

Translators
-----------
* Spanish - [Andrés Hernández](https://gitlab.com/u/auroszx)
* Japanese - [naofum](https://gitlab.com/u/naofumi)
* Russian - [ashed](https://gitlab.com/u/ashed)
* German - [Christian](https://gitlab.com/u/epinez)
* Italian - [Claudio Arseni](https://gitlab.com/Claudinux)
* Dutch - [Nathan van Beelen](https://gitlab.com/nvbln)
* Portugese - [Tiago Avila](https://gitlab.com/Tisila)
* Ukranian - [Sergiy Stupar](https://gitlab.com/Sestowner)
