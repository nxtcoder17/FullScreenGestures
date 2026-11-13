# Full Screen Gestures

Edge-swipe navigation (Back / Home / Recents) for launchers and devices where Android's
built-in gesture navigation is unavailable.

## Quick Settings tile

Add the **Full Screen Gestures** tile from the Quick Settings edit screen. It toggles the
whole gesture mode in one tap:

- **On** →
  - accessibility service enabled
  - `force_fsg_nav_bar = 1`
  - `navigation_mode = 2` (full gesture navigation)
  - tile subtitle: **Gestures ON**
- **Off** →
  - accessibility service disabled (other enabled accessibility services are preserved)
  - `force_fsg_nav_bar = 0`
  - `navigation_mode = 0` (3-button navigation)
  - tile subtitle: **3-button nav**

Turning it off is useful before opening banking apps that refuse to run while an
accessibility service is active.

### Grant the permission

Android does not let an app enable its own accessibility service or change navigation mode
without a secure-settings grant. Run this once:

```sh
adb shell pm grant me.nxtcoder17.fsg android.permission.WRITE_SECURE_SETTINGS
```

Without the grant, the tile shows **Grant adb permission** and tapping it displays the exact
command above. Re-run the grant after uninstalling/reinstalling the app.

### Troubleshooting

Watch the toggle path:

```sh
adb logcat -s GestureModeControl GestureTileService GestureAccessibilityService
```

Changing navigation mode can make SystemUI/the launcher restart briefly on some ROMs. That
is normal and not an app crash.

## Manual navigation-mode command

To force full-screen gestures without the tile:

```adb
settings put global force_fsg_nav_bar 1
```
