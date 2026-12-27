# Pen Zoom

Use a Samsung S Pen to pinch-zoom in Android apps with a single drag. The foreground app handles the two simulated fingertip contacts and sets the zoom limits. The pinch circles are off by default.

## Gestures in 0.7.6

Open **Pen Zoom → Zoom gestures** and turn on any combination. Each switch works independently. Turning both off disconnects the pen helper. The separate **Enable Pen Zoom** switch pauses all gestures without changing your selection. Upgrading keeps both screen gestures and their app filters as you set them. If only the retired button shortcut was enabled, choose a screen gesture to resume zooming.

| Gesture | How to start |
| --- | --- |
| S Pen button + double-tap | While hovering, hold the button. Tap twice in the same spot and drag on the second tap. Keep the button held. |
| Double-tap screen only | Leave the button released. Tap the screen twice with the S Pen and drag on the second tap. |

Pressing the button alone never starts Pen Zoom. Lifting the tip ends the drag. Each screen double-tap allows 330 ms between contacts. Its first tap reaches the foreground app, so choose a spot away from controls.

**Drag right or up to zoom in. Drag left or down to zoom out.** The first clear movement locks the axis until lift. If you start horizontally, a purely vertical movement has no effect. Reverse on the locked axis to undo zoom. Pause by holding still. To change axes, lift and start a new gesture. **Reverse direction** swaps both axes.

## Writing with the S Pen

**Pause double-tap while writing** is on by default under **Zoom gestures**. After a writing stroke, nearby dots and strokes go straight to your app. Each one restarts a 1.2-second pause. You can still zoom by holding the S Pen button through both taps and the drag if that gesture is enabled and allowed in the app. With only plain double-tap enabled, zoom pauses while you write.

Pen Zoom uses movement and timing to estimate when you are writing. It temporarily remembers the last stroke endpoint on the device. Moving to another area or taking the pen out of hover range lets you zoom again immediately. A short drag can look like writing, and a dot followed by another mark can look like a double-tap before the first stroke. For reliable button-only zoom in a notes app, enable **S Pen button + double-tap**, allow it in that app, and block the app under **Double-tap screen only → App filter**.

## Developer settings

In **Zoom settings → Developer settings**, turn on **Show pinch circles** to see the two simulated fingers in any app during a Pen Zoom drag. Start with a sideways drag to move the fingers and circles horizontally. Start with an up or down drag to move them vertically. The circles move apart to zoom in and together to zoom out. They stay still when you pause and disappear when you lift. The guide cannot take taps or focus and has no banner. It shows the positions Pen Zoom requests. The receiving app decides whether to zoom.

Pen Zoom keeps the simulated fingers closer together and away from the edges reserved for Android gestures such as Back. This applies to the first pinch and every restart. Your pen can still travel to the edge, and your sensitivity setting controls the zoom speed.

Near an edge, Pen Zoom shifts the pinch center inward. If the window is too narrow or short for a pinch along your chosen axis, the fingers and circles use the other axis. Your pen still controls zoom along the axis you chose.

On long drags the circles reset when Pen Zoom begins another pinch. To reduce interruptions, the fingers can move closer together before resetting. The default gap between pairs is now 18 ms. If a game misses the release, gets stuck or reverses direction, enable **Longer pause between pinches** to restore the previous 35 ms gap. Neither setting adds a delay to the first pinch.

## App filters

Each gesture has an **App filter** button beneath its switch. Inside that list, **Off** means **Allowed** and **On** means **Blocked**. New apps start with their switches off and can use every globally enabled gesture. Upgrading keeps your saved blocks.

To require the button in Clash of Clans, enable both gestures globally. In the **Double-tap screen only** app filter, turn Clash of Clans **on** (Blocked). In the **S Pen button + double-tap** filter, leave it **off** (Allowed). Other apps can still use both gestures.

Changes save immediately. Use **Blocked only** to review exceptions, or **Allow all** to reset just that gesture. Turning a gesture off globally keeps its list. You can also block an app in both lists to leave its pen input alone. The filters affect Pen Zoom only. Apps may have their own native pen shortcuts.

Search by app name or package name. For apps without a launcher entry, enter the exact package name. Rules follow that package across updates and reinstalls. To try this without switching apps, filter **Pen Zoom** and open **Test live zoom**.

The counters below **Test live zoom** show how many gestures Pen Zoom detected this session and how many received a pinch confirmation from Android. A game can still ignore a pinch Android accepted. The totals reset on reconnect.

The filter follows the foreground task on the phone display. In split screen, focus the intended app first. When a filter is active, switching apps cancels a pending gesture or a drag. If the foreground app cannot be identified, only gestures with exclusions pause until it can be identified again.

## Setup

1. Use a device with a dedicated S Pen digitizer. The app targets Android 14 and newer and was developed for the Galaxy S26 Ultra.
2. Start [Shizuku](https://shizuku.rikka.app/) 13 or newer. Install a signed Pen Zoom APK, then open Pen Zoom.
3. Tap **Open Accessibility**, select **Installed apps → Pen Zoom**, and enable the service. Return to the app and choose **Connect Shizuku**.
4. Choose your gestures and wait for **Pen ready**. Open **Test live zoom** to practice. The butterfly responds only to two-finger movements received by the test window.
5. Try a photo in a full-screen app that supports pinch zoom. Samsung shortcuts can intercept pen button presses. If Air command or Samsung Notes opens, use **Double-tap screen only** to keep your Samsung shortcuts enabled.

Apps can ignore injected touches or apply their own thresholds. Pen Zoom starts another pinch when the simulated fingers reach their travel limits. There is no timer or cumulative scale limit during an active drag.

## Privacy and permissions

Shizuku provides privileged access to a separate pen input device and sends two-finger events. The helper checks the pen device capabilities before using the device. It uses temporary pen coordinates during a qualifying screen tap or drag. An invisible accessibility window near the pen receives the next contact. A screen lock, input loss or display change cancels the gesture. Pen Zoom stores settings and the package IDs you block locally. It lists launcher apps for the picker. Only when an enabled gesture has exclusions does the Shizuku helper check the foreground package during pen interactions. It keeps no app usage or pen history and requests no internet, screenshot, screen-reading or usage-access permissions.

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

The builder uses cached or SHA-256-checked Shizuku 13.1.5 dependencies from Maven Central. It produces `build/PenZoom-0.7.6-unsigned.apk`. Sign it with your own Android signing key before installing. Updates to an existing installation must match that installation’s signing certificate.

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
