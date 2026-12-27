# Building S-Pen Zoom

[Back to the user guide](README.md)

## Build and test

Use Python 3 and a JDK such as 17 or 21. Run the following from the repository root with the JDK tools on PATH.

```sh
sh tests/run.sh
```

The host tests simulate pen reports, Android input dispatch, gesture settings, all 32 combinations of global switches, per-app switches and gesture attempts, app changes, trigger overlap, handwriting, timeouts, axis locking, pauses, reversals, both pinch restart timings, the optional guide and the butterfly test. A real device is required to verify Samsung shortcuts and delivery to a particular app.

For an APK, also set ANDROID_HOME to an Android SDK containing platform 36 and build tools 36.1.0.

```sh
python3 build.py --unsigned
```

The builder uses cached or SHA-256-checked Shizuku 13.1.5 dependencies from Maven Central. It produces `build/PenZoom-0.7.7-unsigned.apk`. Sign it with your own Android signing key before installing. Updates to an existing installation must match that installation’s signing certificate.

The original maintainer can use `python3 build.py --update` with PENZOOM_PROJECT set to the external directory containing the original signing files. The builder checks the certificate before and after signing. Keep keys, passwords and local configuration out of the repository.

[Third-party notices](app/src/main/assets/ThirdPartyNotices.txt)

## Releases

Get signed updates from [GitHub Releases](https://github.com/AutumnWishes/S-PenZoom/releases). Each version includes the installable APK and its SHA-256 checksum. The repository's source archives are for developers.

GitHub Actions runs tests and builds the app on pushes to main and on pull requests. Publishing requires a separate maintainer request. The signing key stays on the maintainer's Mac. A clean GitHub runner rebuilds the app and verifies the signed APK's certificate, version, code, resources and assets before publishing. A release tag points to the source commit on main.

### Maintainer commands

Use a clean checkout of the current main commit with an authenticated Git remote, the Android tools described above, JDK 21, and `PENZOOM_PROJECT` configured. Keep the notes file outside the checkout. Rehearse with the first command. Use the second command to publish a new version.

```sh
python3 scripts/push_release.py --notes ../notes.md
python3 scripts/push_release.py --notes ../notes.md --publish
```

The script sends a signed APK and notes on a temporary verification or publication branch. The [workflow](https://github.com/AutumnWishes/S-PenZoom/actions/workflows/penzoom.yml) removes that branch after success. Inspect failed runs before retrying. The workflow never replaces an existing release. A normal push to main or a manual build run cannot publish.
