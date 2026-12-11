package kz.calendarhotspot;

import android.accessibilityservice.AccessibilityService;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import java.util.List;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

public final class CalendarHotspotService extends AccessibilityService {
    private static final String HOME_PACKAGE = "com.miui.home";
    private static final String GOOGLE_PACKAGE = "com.google.android.calendar";
    private static final String GOOGLE_ACTIVITY = "com.android.calendar.AllInOneActivity";

    private WindowManager windowManager;
    private View overlay;
    private boolean overlayIsCalibration;
    private boolean homeIsForeground;
    private long suppressHomeUntilMs;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private Runnable pendingEventSync;

    // Polling is a fallback for HyperOS builds that occasionally omit or
    // mislabel launcher window events.
    private final Runnable foregroundWatchdog = new Runnable() {
        @Override
        public void run() {
            syncForeground(null, -1);
            mainHandler.postDelayed(this, 350);
        }
    };

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        mainHandler.removeCallbacks(foregroundWatchdog);
        mainHandler.post(foregroundWatchdog);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null) {
            return;
        }

        int eventType = event.getEventType();
        if (eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                && eventType != AccessibilityEvent.TYPE_WINDOWS_CHANGED) {
            return;
        }

        final String eventPackage = event.getPackageName() == null
                ? null : event.getPackageName().toString();

        if (pendingEventSync != null) {
            mainHandler.removeCallbacks(pendingEventSync);
        }
        pendingEventSync = () -> syncForeground(eventPackage, eventType);
        mainHandler.postDelayed(pendingEventSync, 120);
    }

    /**
     * Do not assume that an event sent by the launcher means that the
     * launcher is currently visible. Read the active window's package first.
     */
    private void syncForeground(String fallbackPackage, int fallbackEventType) {
        if (windowManager == null) {
            return;
        }

        String foregroundPackage = getForegroundPackage();
        if (foregroundPackage == null
                && fallbackEventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            // Older/vendor builds may temporarily return no active root.
            // Only a window-state event is a safe fallback; windows-changed
            // events can be emitted while another app is on top.
            foregroundPackage = fallbackPackage;
        }

        if (foregroundPackage == null) {
            return;
        }

        if (HOME_PACKAGE.equals(foregroundPackage)) {
            if (SystemClock.uptimeMillis() < suppressHomeUntilMs) {
                homeIsForeground = false;
                hideOverlay();
                return;
            }
            homeIsForeground = true;
            ensureOverlay();
        } else {
            homeIsForeground = false;
            hideOverlay();
        }
    }

    private String getForegroundPackage() {
        try {
            AccessibilityNodeInfo activeRoot = getRootInActiveWindow();
            if (activeRoot != null) {
                CharSequence packageName = activeRoot.getPackageName();
                String result = packageName == null ? null : packageName.toString();
                activeRoot.recycle();
                if (result != null && !result.isEmpty()) {
                    return result;
                }
            }
        } catch (RuntimeException ignored) {
            // Fall through to the active-window list.
        }

        try {
            List<AccessibilityWindowInfo> windows = getWindows();
            if (windows != null) {
                for (AccessibilityWindowInfo window : windows) {
                    if (window != null && window.isActive()) {
                        AccessibilityNodeInfo root = window.getRoot();
                        if (root != null) {
                            CharSequence packageName = root.getPackageName();
                            String result = packageName == null ? null : packageName.toString();
                            root.recycle();
                            if (result != null && !result.isEmpty()) {
                                return result;
                            }
                        }
                    }
                }
            }
        } catch (RuntimeException ignored) {
            // The next accessibility event or watchdog pass will retry.
        }
        return null;
    }

    private void ensureOverlay() {
        if (windowManager == null || !homeIsForeground) {
            return;
        }

        android.content.SharedPreferences prefs =
                getSharedPreferences(MainActivity.PREFS, MODE_PRIVATE);

        boolean calibrating = prefs.getBoolean(
                MainActivity.KEY_CALIBRATION_REQUESTED, false);
        boolean calibrated = prefs.getBoolean(
                MainActivity.KEY_CALIBRATED, false);

        if (!calibrating && !calibrated) {
            hideOverlay();
            return;
        }

        if (overlay != null && overlayIsCalibration == calibrating) {
            overlay.setVisibility(View.VISIBLE);
            return;
        }

        removeOverlay();
        if (calibrating) {
            showCalibrationOverlay(prefs);
        } else {
            showInvisibleHotspot(prefs);
        }
    }

    private void refreshOverlay() {
        if (windowManager == null) return;

        android.content.SharedPreferences prefs =
                getSharedPreferences(MainActivity.PREFS, MODE_PRIVATE);

        boolean calibrating = prefs.getBoolean(
                MainActivity.KEY_CALIBRATION_REQUESTED, false);
        boolean calibrated = prefs.getBoolean(
                MainActivity.KEY_CALIBRATED, false);

        if (!homeIsForeground || (!calibrating && !calibrated)) {
            hideOverlay();
            return;
        }

        if (overlay != null && overlayIsCalibration == calibrating) {
            overlay.setVisibility(View.VISIBLE);
            return;
        }

        removeOverlay();
        if (calibrating) showCalibrationOverlay(prefs);
        else showInvisibleHotspot(prefs);
    }

    private void showCalibrationOverlay(android.content.SharedPreferences prefs) {
        int width = prefs.getInt("width_px", dp(132));
        int height = prefs.getInt("height_px", dp(54));
        int x = prefs.getInt("x_px", dp(20));
        int y = prefs.getInt("y_px", dp(250));

        FrameLayout box = new FrameLayout(this);
        GradientDrawable background = new GradientDrawable();
        background.setColor(0xFF246BCE);
        background.setCornerRadius(dp(10));
        background.setStroke(dp(2), Color.WHITE);
        box.setBackground(background);

        TextView label = new TextView(this);
        label.setText("ПЕРЕТАЩИ НА ДАТУ\nПотяни угол для размера\nКоснись для сохранения");
        label.setTextColor(Color.WHITE);
        label.setTextSize(12);
        label.setGravity(Gravity.CENTER);
        label.setPadding(dp(5), dp(4), dp(5), dp(4));
        box.addView(label, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        WindowManager.LayoutParams params = createParams(width, height, x, y);
        final float[] start = new float[2];
        final int[] startPos = new int[2];
        final int[] startSize = new int[2];
        final boolean[] moved = new boolean[1];
        final boolean[] resizing = new boolean[1];

        box.setOnTouchListener((view, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    start[0] = event.getRawX();
                    start[1] = event.getRawY();
                    startPos[0] = params.x;
                    startPos[1] = params.y;
                    startSize[0] = params.width;
                    startSize[1] = params.height;
                    moved[0] = false;
                    resizing[0] = event.getX() >= view.getWidth() - dp(25)
                            && event.getY() >= view.getHeight() - dp(25);
                    return true;

                case MotionEvent.ACTION_MOVE:
                    float dx = event.getRawX() - start[0];
                    float dy = event.getRawY() - start[1];
                    if (Math.abs(dx) + Math.abs(dy) > dp(5)) moved[0] = true;

                    if (resizing[0]) {
                        params.width = clamp(startSize[0] + Math.round(dx), dp(60), dp(260));
                        params.height = clamp(startSize[1] + Math.round(dy), dp(30), dp(130));
                    } else {
                        params.x = Math.max(0, startPos[0] + Math.round(dx));
                        params.y = Math.max(0, startPos[1] + Math.round(dy));
                    }

                    try {
                        windowManager.updateViewLayout(box, params);
                    } catch (IllegalArgumentException ignored) {
                        return true;
                    }
                    return true;

                case MotionEvent.ACTION_UP:
                    // Persist every completed drag/resize gesture immediately.
                    // Previously dimensions were saved only on a stationary tap,
                    // so a resize could appear applied while the hotspot kept
                    // using older saved bounds.
                    prefs.edit()
                            .putInt("x_px", params.x)
                            .putInt("y_px", params.y)
                            .putInt("width_px", params.width)
                            .putInt("height_px", params.height)
                            .apply();

                    if (!moved[0]) {
                        prefs.edit()
                                .putBoolean(MainActivity.KEY_CALIBRATED, true)
                                .putBoolean(MainActivity.KEY_CALIBRATION_REQUESTED, false)
                                .apply();
                        Toast.makeText(this, "Область даты сохранена", Toast.LENGTH_SHORT).show();
                        removeOverlay();
                        showInvisibleHotspot(prefs);
                    }
                    return true;
            }
            return true;
        });

        overlayIsCalibration = true;
        addOverlay(box, params);
    }

    private void showInvisibleHotspot(android.content.SharedPreferences prefs) {
        int width = prefs.getInt("width_px", dp(132));
        int height = prefs.getInt("height_px", dp(54));
        int x = prefs.getInt("x_px", dp(20));
        int y = prefs.getInt("y_px", dp(250));

        View hotspot = new View(this);
        hotspot.setBackgroundColor(0x01000000);
        hotspot.setClickable(true);
        hotspot.setOnClickListener(v -> openGoogleCalendar());

        overlayIsCalibration = false;
        addOverlay(hotspot, createParams(width, height, x, y));
    }

    private WindowManager.LayoutParams createParams(int width, int height, int x, int y) {
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                width,
                height,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.LEFT;
        params.x = x;
        params.y = y;
        return params;
    }

    private void addOverlay(View view, WindowManager.LayoutParams params) {
        try {
            windowManager.addView(view, params);
            overlay = view;
        } catch (RuntimeException e) {
            Toast.makeText(this, "Не удалось создать область: " + e.getMessage(),
                    Toast.LENGTH_LONG).show();
        }
    }

    private void hideOverlay() {
        if (overlay != null) {
            overlay.setVisibility(View.GONE);
        }
    }

    private void removeOverlay() {
        if (overlay != null && windowManager != null) {
            try {
                windowManager.removeView(overlay);
            } catch (IllegalArgumentException ignored) {
                // Window was already detached.
            }
            overlay = null;
        }
    }

    private void openGoogleCalendar() {
        // Do not let a delayed launcher event recreate the hotspot during
        // the short transition from the home screen to Google Calendar.
        homeIsForeground = false;
        suppressHomeUntilMs = SystemClock.uptimeMillis() + 1500;
        hideOverlay();

        Uri uri = Uri.parse("content://com.android.calendar/view/4");
        Intent intent = new Intent(Intent.ACTION_VIEW, uri);
        intent.setComponent(new ComponentName(GOOGLE_PACKAGE, GOOGLE_ACTIVITY));
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);

        try {
            startActivity(intent);
        } catch (RuntimeException firstError) {
            Intent fallback = new Intent(Intent.ACTION_VIEW, uri);
            fallback.setComponent(new ComponentName(
                    GOOGLE_PACKAGE,
                    "com.google.android.calendar.allinone.AllInOneCalendarActivity"));
            fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            try {
                startActivity(fallback);
            } catch (RuntimeException secondError) {
                Toast.makeText(this, "Не удалось открыть Google Calendar",
                        Toast.LENGTH_LONG).show();
                suppressHomeUntilMs = 0;
                homeIsForeground = true;
                refreshOverlay();
            }
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    @Override
    public void onInterrupt() {
        mainHandler.removeCallbacks(foregroundWatchdog);
        if (pendingEventSync != null) mainHandler.removeCallbacks(pendingEventSync);
        homeIsForeground = false;
        removeOverlay();
    }

    @Override
    public void onDestroy() {
        mainHandler.removeCallbacks(foregroundWatchdog);
        if (pendingEventSync != null) mainHandler.removeCallbacks(pendingEventSync);
        removeOverlay();
        super.onDestroy();
    }
}
