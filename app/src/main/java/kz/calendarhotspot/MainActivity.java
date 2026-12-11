package kz.calendarhotspot;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.view.accessibility.AccessibilityManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

public final class MainActivity extends Activity {
    static final String PREFS = "hotspot_config";
    static final String KEY_CALIBRATION_REQUESTED = "calibration_requested";
    static final String KEY_CALIBRATED = "calibrated";

    private TextView status;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        int pad = dp(18);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(this);
        title.setText("Google Calendar для даты");
        title.setTextSize(22);
        title.setPadding(0, 0, 0, dp(12));
        content.addView(title);

        TextView explanation = new TextView(this);
        explanation.setText(
                "Приложение не меняет виджет Xiaomi. Оно создаёт прозрачную сенсорную зону поверх даты. " +
                "Нажатие в этой зоне открывает Google Calendar. Часы и температура остаются без изменений.\n\n" +
                "Настройка:\n" +
                "1. Разреши службу доступности этой программы.\n" +
                "2. Вернись сюда и нажми «Настроить область даты».\n" +
                "3. На рабочем столе перетащи синюю область на дату. Изменять размер можно за нижний правый угол.\n" +
                "4. Коснись области, чтобы сохранить. Она станет невидимой.\n\n" +
                "Важно: зона действует на координатах рабочего стола, пока открыт лаунчер Xiaomi. На других страницах рабочего стола она также будет находиться в том же месте."
        );
        explanation.setTextSize(16);
        content.addView(explanation);

        status = new TextView(this);
        status.setTextSize(14);
        status.setPadding(0, dp(16), 0, dp(16));
        content.addView(status);

        Button enable = new Button(this);
        enable.setText("Открыть настройки доступности");
        enable.setOnClickListener(v ->
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        content.addView(enable);

        Button calibrate = new Button(this);
        calibrate.setText("Настроить область даты");
        calibrate.setOnClickListener(v -> beginCalibration());
        content.addView(calibrate);

        Button reset = new Button(this);
        reset.setText("Сбросить область");
        reset.setOnClickListener(v -> {
            getSharedPreferences(PREFS, MODE_PRIVATE)
                    .edit()
                    .putBoolean(KEY_CALIBRATED, false)
                    .putBoolean(KEY_CALIBRATION_REQUESTED, false)
                    .apply();
            updateStatus();
        });
        content.addView(reset);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(content);
        setContentView(scroll);
        updateStatus();
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateStatus();
    }

    private void beginCalibration() {
        if (!isServiceEnabled()) {
            status.setText("Сначала включи службу доступности выше, затем вернись сюда.");
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            return;
        }

        getSharedPreferences(PREFS, MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_CALIBRATION_REQUESTED, true)
                .apply();

        Intent home = new Intent(Intent.ACTION_MAIN);
        home.addCategory(Intent.CATEGORY_HOME);
        home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(home);
        finish();
    }

    private boolean isServiceEnabled() {
        AccessibilityManager manager =
                (AccessibilityManager) getSystemService(Context.ACCESSIBILITY_SERVICE);
        if (manager == null) return false;

        String expected = new ComponentName(this, CalendarHotspotService.class)
                .flattenToString();

        List<AccessibilityServiceInfo> enabled =
                manager.getEnabledAccessibilityServiceList(
                        AccessibilityServiceInfo.FEEDBACK_ALL_MASK);

        for (AccessibilityServiceInfo info : enabled) {
            if (info.getId() != null && info.getId().equalsIgnoreCase(expected)) {
                return true;
            }
        }
        return false;
    }

    private void updateStatus() {
        if (status == null) return;
        boolean enabled = isServiceEnabled();
        boolean calibrated = getSharedPreferences(PREFS, MODE_PRIVATE)
                .getBoolean(KEY_CALIBRATED, false);
        status.setText("Служба доступности: " + (enabled ? "включена" : "выключена") +
                "\nОбласть даты: " + (calibrated ? "настроена" : "не настроена"));
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
