# Pen Zoom

Use a Samsung S Pen to pinch-zoom in Android apps with a single drag. The foreground app handles the two simulated fingertip contacts and sets the zoom limits. Pen Zoom draws no dots or banner.

## Gestures in 0.7.0

Open **Pen Zoom → Zoom gestures** and turn on any combination. Each switch works independently. Turning all three off disconnects the pen helper. The separate **Enable Pen Zoom** switch pauses all gestures without changing your selection. Upgrading preserves your existing gesture selections, sensitivity, direction and on/off setting.

| Gesture | How to start |
| --- | --- |
| S Pen button + double-tap | While hovering, hold the button. Tap twice in the same spot and drag on the second tap. Keep the button held. |
| Double-tap screen only | Leave the button released. Tap the screen twice with the S Pen and drag on the second tap. |
| Double-click S Pen button | Hover near the zoom point. Press and release the button twice quickly. Stay in hover range, touch the screen once within 1.5 seconds, and drag. |

The button shortcut arms one drag. Touch within 1.5 seconds and keep the tip down as long as you like. Leaving hover range or pressing the button again cancels the shortcut. Lifting the tip ends the drag. Each screen double-tap allows 330 ms between contacts. Its first tap reaches the foreground app, so choose a spot away from controls.

**Drag right or up to zoom in. Drag left or down to zoom out.** The first clear movement locks the axis until lift. If you start horizontally, a purely vertical movement has no effect. Reverse on the locked axis to undo zoom. Pause by holding still. To change axes, lift and start a new gesture. **Reverse direction** swaps both axes.

## App filters

Each gesture has an **App filter** button beneath its switch. **On** allows that gesture in the app. **Off** blocks it there. Existing and newly installed apps start allowed. A gesture must also be enabled globally.

For example, to use only **S Pen button + double-tap** in one photo app while keeping all three gestures available elsewhere, enable all three gestures. Open each app filter, search for the photo app, and set its switches as follows.

| App filter | Photo app | Other apps |
| --- | --- | --- |
| S Pen button + double-tap | On | On |
| Double-tap screen only | Off | On |
| Double-click S Pen button | Off | On |

Changes save immediately. Use **Blocked only** to review exceptions, or **Allow all** to reset just that gesture. Turning a gesture off globally keeps its list. You can also turn off an app in all three lists to leave its pen input alone. The filters affect Pen Zoom only. Apps may have their own native pen shortcuts.

Search by app name or package name. For apps without a launcher entry, enter the exact package name. Rules follow that package across updates and reinstalls. To try this without switching apps, filter **Pen Zoom** and open **Test live zoom**.

The filter follows the foreground task on the phone display. In split screen, focus the intended app first. When a filter is active, switching apps cancels a pending gesture or a drag. If the foreground app cannot be identified, only gestures with exclusions pause until it can be identified again.

## Setup

1. Use a device with a dedicated S Pen digitizer. The app targets Android 14 and newer and was developed for the Galaxy S26 Ultra.
2. Start [Shizuku](https://shizuku.rikka.app/) 13 or newer. Install a signed Pen Zoom APK, then open Pen Zoom.
3. Tap **Open Accessibility**, select **Installed apps → Pen Zoom**, and enable the service. Return to the app and choose **Connect Shizuku**.
4. Choose your gestures and wait for **Pen ready**. Open **Test live zoom** to practice. The butterfly responds only to two-finger movements received by the test window.
5. Try a photo in a full-screen app that supports pinch zoom. Samsung shortcuts can intercept pen button presses. If you see a menu, check the Air command button shortcut. If Notes opens, check Quick notes. The screen-only gesture avoids these button shortcuts.

Apps can ignore injected touches or apply their own thresholds. Pen Zoom starts another pinch when the simulated fingers reach their travel limits. There is no timer or cumulative scale limit during an active drag.

## Privacy and permissions

Shizuku provides privileged access to a separate pen input device and sends two-finger events. The helper checks the pen device capabilities before using the device. It uses temporary pen coordinates during a qualifying tap, an armed hover or a drag. An invisible accessibility window near the pen receives the next contact. A screen lock, input loss or display change cancels the gesture. Pen Zoom stores settings and the package IDs you block locally. It lists launcher apps for the picker. Only when an enabled gesture has exclusions does the Shizuku helper check the foreground package during pen interactions. It keeps no app usage or pen history and requests no internet, screenshot, screen-reading or usage-access permissions.

## Build and test

Use Python 3 and a JDK such as 17 or 21. Run the following from the repository root with the JDK tools on PATH.

```sh
sh tests/run.sh
```

The host tests simulate pen reports, Android input dispatch, gesture settings, all 192 combinations of global switches, per-app switches and gesture attempts, app changes, trigger overlap, timeouts, axis locking, pauses, reversals and the butterfly test. A real device is required to verify Samsung shortcuts and delivery to a particular app.

For an APK, also set ANDROID_HOME to an Android SDK containing platform 36 and build tools 36.1.0.

```sh
python3 build.py --unsigned
```

The builder uses cached or SHA-256-checked Shizuku 13.1.5 dependencies from Maven Central. It produces `build/PenZoom-0.7.0-unsigned.apk`. Sign it with your own Android signing key before installing. Updates to an existing installation must match that installation’s signing certificate.

The original maintainer can use `python3 build.py --update` with PENZOOM_PROJECT set to the external directory containing the original signing files. The builder checks the certificate before and after signing. Keep keys, passwords and local configuration out of the repository.

[Third-party notices](app/src/main/assets/ThirdPartyNotices.txt)
