# Google Calendar Date Hotspot

A no-root workaround for the Xiaomi MAML weather widget on HyperOS.

## What it does

The Xiaomi launcher calls a legacy calendar content URI when the date area is tapped. On the observed phone, the system CalendarProvider reports that the URI path is unknown, while an explicit launch of Google Calendar's activity succeeds.

An ordinary ACTION_VIEW activity filter cannot intercept a ContentResolver.getType() provider lookup. This app therefore uses a different method: a small, transparent accessibility overlay is positioned over the date area. It only appears while the Xiaomi launcher is the foreground app. Tapping the hotspot explicitly launches the Google Calendar activity that was tested on the phone.

- Clock area remains handled by Xiaomi (alarm).
- Temperature area remains handled by Xiaomi (weather).
- Date hotspot opens Google Calendar.
- No root, bootloader unlock, or modification of the Xiaomi Weather APK is required.

## Setup

1. Install the debug APK.
2. Open the app and enable "Перехват нажатия на дату" in Android Accessibility settings.
3. Return to the app and choose "Настроить область даты".
4. On the home screen, drag the blue rectangle over the date portion of the Xiaomi weather widget.
5. Drag its bottom-right corner to resize it.
6. Tap the rectangle to save. It becomes transparent.
7. Tap the date area to test Google Calendar.

To recalibrate, open the app and tap "Настроить область даты" again. To stop intercepting, disable the accessibility service in Settings.

## Important limitation

The hotspot is fixed at screen coordinates while com.miui.home is foreground. If another home-screen page has an icon or control underneath the same coordinates, tapping that location on that page will also open Google Calendar. Keep the hotspot location clear on other home-screen pages or disable the service when not needed.

## Privacy

The accessibility service subscribes only to window-state/window-list changes and is configured with canRetrieveWindowContent=false. It does not inspect text or content inside apps. It uses TYPE_ACCESSIBILITY_OVERLAY and does not request the general "display over other apps" permission.

## Build

GitHub Actions builds app-debug.apk on every push to main.
