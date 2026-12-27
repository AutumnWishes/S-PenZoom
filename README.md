# S-Pen Zoom

Zoom in on photos, maps, and games without putting down your Samsung S Pen. Hold the side button, double-tap, and drag on the second tap. You can also zoom without the button and choose which gesture works in each app.

[Download the latest APK](https://github.com/AutumnWishes/S-PenZoom/releases/latest) · [Set up Shizuku](https://shizuku.rikka.app/guide/setup/)

You’ll need a compatible Samsung device with an S Pen, Android 14 or newer, and Shizuku 13 or newer. Each app decides how far you can zoom.

## Try your first zoom

1. Start Shizuku and install the **.apk** from the [latest release](https://github.com/AutumnWishes/S-PenZoom/releases/latest). If you already have Pen Zoom, choose **Update** to keep your settings.
2. Open **S-Pen Zoom → Open Accessibility → Installed apps**. Turn on **S-Pen Zoom**. Older versions appear as **Pen Zoom**.
3. Return to the app, tap **Connect Shizuku**, and allow access.
4. Tap **Test live zoom**. Hover over the butterfly, hold the side button, and tap twice. Keep the button held and the tip down on the second tap.

**Drag up or right to zoom in. Drag down or left to zoom out.** Hold still to pause. Lift the tip to finish.

Your first drag sets the direction. If you start sideways, moving up or down won’t affect the zoom. Lift and start again to switch axes. You can adjust **Sensitivity** or **Reverse direction** under **Zoom settings**.

## Zoom without the button

Turn on **Double-tap screen only** under **Zoom gestures**. This also helps if pressing the button opens Air command or Samsung Notes.

**Pause double-tap while writing** is on by default. When the app detects handwriting, nearby taps go to your writing app. Plain double-tap zoom returns after a 1.2-second pause.

## Require the button in just one app

For example, to avoid accidental zooms while taking notes, enable both gestures.

- Under **Double-tap screen only → App filter**, turn your notes app **on** to block that gesture.
- Under **S Pen button + double-tap → App filter**, leave your notes app **off** to allow it.

New apps allow every enabled gesture. Block both gestures in any app where you never want S-Pen Zoom.

## Get updates in Discoverium

Choose **Add app** and paste this into **App source URL**.

```text
https://github.com/AutumnWishes/S-PenZoom
```

## If zoom feels off

- **A tap opens something.** Start away from links or buttons. Your first tap still reaches the app.
- **A game stops zooming.** Try **Zoom settings → Developer settings → Longer pause between pinches**. Some apps handle pinch gestures differently.

## Privacy and permissions

Accessibility lets S-Pen Zoom handle the second tap. Shizuku lets it follow the pen and send a two-finger pinch. If you block apps, it checks which app is open.

Your settings and blocked apps stay on your device. S-Pen Zoom uses pen positions briefly, keeps no writing or app history, and has no internet, screen-reading, or screenshot permission.

[Build and release guide](BUILDING.md) · [Third-party notices](app/src/main/assets/ThirdPartyNotices.txt)
