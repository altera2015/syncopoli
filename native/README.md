Native tools
============

The app runs three programs, built here for each Android ABI from upstream releases:

| Program in the APK      | Built from                                      |
|-------------------------|-------------------------------------------------|
| `librsync.so`           | rsync (`rsync`)                                 |
| `libssh.so`             | Dropbear's SSH client (`dbclient`)              |
| `libdropbearconvert.so` | Dropbear's key converter (`dropbearconvert`)    |

`build.sh` downloads the archives named in `sources.env`, checks their SHA-256, applies the
patches in `patches/<name>/`, and cross-compiles with the NDK. Gradle runs it
(`:app:packageNativeTools`), so `./gradlew assembleDebug` is all that's needed.

rsync is built unmodified, with optional libraries off (zlib comes from Android). Dropbear gets
`dropbear/localoptions.h` and two small patches:

* `print-host-key.patch`: `dbclient -C host` prints the server's key and fingerprint and exits.
  The app shows the fingerprint and, once the user confirms, writes the key to known_hosts.
* `password-once.patch`: the password the app passes in `DROPBEAR_PASSWORD` is sent once; a
  rejected password ends the connection instead of being retried until the server gives up.

Updating
--------
1. Download the new release and its signature, and verify it:
   * rsync: `https://download.samba.org/pub/rsync/src/rsync-X.Y.Z.tar.gz{,.asc}`. 3.5.2 is signed
     by key `8EDF 88F4 731A 1E8B 45D6 7FBE 6909 546B 2C52 EC2D`, which also signs the release
     tags in https://github.com/RsyncProject/rsync.
   * Dropbear: `https://matt.ucc.asn.au/dropbear/releases/dropbear-YYYY.NN.tar.bz2{,.asc}`,
     signed by `F734 7EF2 EE2E 07A2 6762 8CA9 4493 1494 F29C 6773`.

   ```
   gpg --recv-keys <fingerprint>
   gpg --verify rsync-X.Y.Z.tar.gz.asc rsync-X.Y.Z.tar.gz
   sha256sum rsync-X.Y.Z.tar.gz
   ```
2. Put the version, URL and SHA-256 in `sources.env`.
3. Build. If a patch no longer applies, update it against the new source.
4. Check on a device or emulator: SSH sync with a key and with a password, an rsync daemon sync,
   the server folder browser, the new-server and changed-server prompts, and key import.
