package kz.calendarhotspot;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.Settings;
import android.view.View;
import android.view.accessibility.AccessibilityManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    static final String PREFS = "hotspot_config";
    static final String KEY_CALIBRATION_REQUESTED = "calibration_requested";
    static final String KEY_CALIBRATED = "calibrated";

    private static final String UPDATE_REPO = "Le0n1Dos/calendar-hotspot-updates";
    private static final String APK_ASSET_NAME = "app-release.apk";
    private static final int REQUEST_INSTALL_PERMISSION = 1201;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private TextView status;
    private Button updateButton;
    private String updateUrl;
    private int availableVersionCode;
    private File downloadedApk;
    private boolean checkingOrDownloading;
    private boolean waitingForInstallPermission;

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

        TextView version = new TextView(this);
        version.setText("Версия " + BuildConfig.VERSION_NAME);
        version.setTextSize(13);
        content.addView(version);

        TextView updateTitle = new TextView(this);
        updateTitle.setText("Обновления");
        updateTitle.setTextSize(18);
        updateTitle.setPadding(0, dp(18), 0, dp(6));
        content.addView(updateTitle);

        TextView updateDescription = new TextView(this);
        updateDescription.setText("Проверка новых версий через GitHub. Перед установкой Android покажет системное подтверждение.");
        updateDescription.setTextSize(14);
        content.addView(updateDescription);

        status = new TextView(this);
        status.setTextSize(14);
        status.setPadding(0, dp(10), 0, dp(8));
        status.setText("Нажми кнопку, чтобы проверить наличие обновлений.");
        content.addView(status);

        Button checkButton = new Button(this);
        checkButton.setText("Проверить обновления");
        checkButton.setOnClickListener(v -> checkForUpdates());
        content.addView(checkButton);

        updateButton = new Button(this);
        updateButton.setVisibility(View.GONE);
        updateButton.setOnClickListener(v -> downloadAndInstall());
        content.addView(updateButton);

        TextView setupTitle = new TextView(this);
        setupTitle.setText("Настройка области даты");
        setupTitle.setTextSize(18);
        setupTitle.setPadding(0, dp(20), 0, dp(6));
        content.addView(setupTitle);

        TextView explanation = new TextView(this);
        explanation.setText(
                "Приложение не меняет виджет Xiaomi. Оно создаёт прозрачную сенсорную зону поверх даты. " +
                "Нажатие в этой зоне открывает Google Calendar. Часы и температура остаются без изменений.\n\n" +
                "1. Разреши службу доступности этой программы.\n" +
                "2. Нажми «Настроить область даты».\n" +
                "3. На рабочем столе перетащи синюю область на дату. Размер меняется за нижний правый угол.\n" +
                "4. Коснись области, чтобы сохранить. Она станет невидимой.\n\n" +
                "Зона находится на одних и тех же координатах всех страниц рабочего стола."
        );
        explanation.setTextSize(15);
        content.addView(explanation);

        TextView serviceStatus = new TextView(this);
        serviceStatus.setTextSize(14);
        serviceStatus.setPadding(0, dp(14), 0, dp(8));
        content.addView(serviceStatus);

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
            updateServiceStatus(serviceStatus);
        });
        content.addView(reset);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(content);
        setContentView(scroll);
        updateServiceStatus(serviceStatus);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (waitingForInstallPermission && downloadedApk != null && downloadedApk.exists()
                && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                && getPackageManager().canRequestPackageInstalls()) {
            waitingForInstallPermission = false;
            installDownloadedApk();
        }
    }

    private void checkForUpdates() {
        if (checkingOrDownloading) return;
        checkingOrDownloading = true;
        status.setText("Проверяю GitHub…");
        updateButton.setVisibility(View.GONE);

        executor.execute(() -> {
            HttpURLConnection connection = null;
            try {
                URL url = new URL("https://api.github.com/repos/" + UPDATE_REPO + "/releases/latest");
                connection = (HttpURLConnection) url.openConnection();
                connection.setRequestMethod("GET");
                connection.setRequestProperty("Accept", "application/vnd.github+json");
                connection.setRequestProperty("User-Agent", "CalendarHotspot-Android");
                connection.setConnectTimeout(15000);
                connection.setReadTimeout(20000);

                int responseCode = connection.getResponseCode();
                if (responseCode == 404) {
                    throw new IllegalStateException("В репозитории пока нет опубликованного релиза.");
                }
                if (responseCode != 200) {
                    throw new IllegalStateException("GitHub ответил кодом " + responseCode);
                }

                StringBuilder jsonText = new StringBuilder();
                try (InputStream input = connection.getInputStream()) {
                    byte[] buffer = new byte[4096];
                    int count;
                    while ((count = input.read(buffer)) != -1) {
                        jsonText.append(new String(buffer, 0, count, java.nio.charset.StandardCharsets.UTF_8));
                    }
                }

                JSONObject release = new JSONObject(jsonText.toString());
                String tag = release.getString("tag_name");
                int remoteCode = parseVersionCode(tag);
                JSONArray assets = release.getJSONArray("assets");
                String apkUrl = null;

                for (int i = 0; i < assets.length(); i++) {
                    JSONObject asset = assets.getJSONObject(i);
                    if (APK_ASSET_NAME.equals(asset.getString("name"))) {
                        apkUrl = asset.getString("browser_download_url");
                        break;
                    }
                }

                if (apkUrl == null) {
                    throw new IllegalStateException("В релизе не найден файл " + APK_ASSET_NAME);
                }

                final String foundUrl = apkUrl;
                final int foundCode = remoteCode;
                final String foundTag = tag;

                runOnUiThread(() -> {
                    checkingOrDownloading = false;
                    if (foundCode > BuildConfig.VERSION_CODE) {
                        updateUrl = foundUrl;
                        availableVersionCode = foundCode;
                        status.setText("Доступна новая версия " + foundTag + ". Установлена версия " + BuildConfig.VERSION_NAME + ".");
                        updateButton.setText("Скачать и установить");
                        updateButton.setVisibility(View.VISIBLE);
                    } else {
                        status.setText("Установлена последняя версия (" + BuildConfig.VERSION_NAME + ").");
                    }
                });
            } catch (Exception e) {
                String message = e.getMessage() == null ? "Не удалось проверить обновления." : e.getMessage();
                runOnUiThread(() -> {
                    checkingOrDownloading = false;
                    status.setText("Ошибка проверки: " + message);
                });
            } finally {
                if (connection != null) connection.disconnect();
            }
        });
    }

    private int parseVersionCode(String tag) {
        String digits = tag.replaceAll("[^0-9]", "");
        if (digits.isEmpty()) throw new IllegalStateException("Неверный номер версии релиза: " + tag);
        return Integer.parseInt(digits);
    }

    private void downloadAndInstall() {
        if (updateUrl == null || checkingOrDownloading) return;
        checkingOrDownloading = true;
        updateButton.setEnabled(false);
        status.setText("Скачиваю обновление…");

        executor.execute(() -> {
            HttpURLConnection connection = null;
            try {
                URL url = new URL(updateUrl);
                connection = (HttpURLConnection) url.openConnection();
                connection.setRequestMethod("GET");
                connection.setRequestProperty("User-Agent", "CalendarHotspot-Android");
                connection.setConnectTimeout(20000);
                connection.setReadTimeout(30000);
                connection.setInstanceFollowRedirects(true);

                int code = connection.getResponseCode();
                if (code != 200) throw new IllegalStateException("Ошибка скачивания: HTTP " + code);

                File folder = new File(getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "updates");
                if (!folder.exists() && !folder.mkdirs()) {
                    throw new IllegalStateException("Не удалось создать папку для обновления.");
                }

                File apk = new File(folder, APK_ASSET_NAME + ".tmp");
                try (InputStream input = connection.getInputStream();
                     FileOutputStream output = new FileOutputStream(apk)) {
                    byte[] buffer = new byte[8192];
                    int count;
                    while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
                    output.getFD().sync();
                }

                File ready = new File(folder, APK_ASSET_NAME);
                if (ready.exists() && !ready.delete()) throw new IllegalStateException("Не удалось заменить старый APK.");
                if (!apk.renameTo(ready)) throw new IllegalStateException("Не удалось сохранить скачанный APK.");

                runOnUiThread(() -> {
                    checkingOrDownloading = false;
                    updateButton.setEnabled(true);
                    downloadedApk = ready;
                    status.setText("Обновление скачано. Перед установкой Android запросит разрешение, если оно ещё не выдано.");
                    installDownloadedApk();
                });
            } catch (Exception e) {
                String message = e.getMessage() == null ? "Не удалось скачать обновление." : e.getMessage();
                runOnUiThread(() -> {
                    checkingOrDownloading = false;
                    updateButton.setEnabled(true);
                    status.setText("Ошибка скачивания: " + message);
                });
            } finally {
                if (connection != null) connection.disconnect();
            }
        });
    }

    private void installDownloadedApk() {
        if (downloadedApk == null || !downloadedApk.exists()) return;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                && !getPackageManager().canRequestPackageInstalls()) {
            status.setText("Разреши этому приложению устанавливать обновления из этого источника, затем вернись сюда.");
            waitingForInstallPermission = true;
            Intent permission = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + getPackageName()));
            startActivityForResult(permission, REQUEST_INSTALL_PERMISSION);
            return;
        }

        try {
            Uri apkUri = FileProvider.getUriForFile(
                    this, getPackageName() + ".fileprovider", downloadedApk);
            Intent install = new Intent(Intent.ACTION_VIEW);
            install.setDataAndType(apkUri, "application/vnd.android.package-archive");
            install.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(install);
        } catch (Exception e) {
            status.setText("Не удалось запустить установщик: " + e.getMessage());
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_INSTALL_PERMISSION) {
            waitingForInstallPermission = false;
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O
                    || getPackageManager().canRequestPackageInstalls()) {
                installDownloadedApk();
            } else {
                status.setText("Разрешение не выдано. Обновление скачано; можно разрешить установку позже.");
            }
        }
    }

    private void beginCalibration() {
        if (!isServiceEnabled()) {
            status.setText("Сначала включи службу доступности в настройках.");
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
        String enabledServices = Settings.Secure.getString(
                getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (enabledServices == null) return false;

        ComponentName component = new ComponentName(this, CalendarHotspotService.class);
        String longName = component.flattenToString();
        String shortName = component.flattenToShortString();

        for (String entry : enabledServices.split(":")) {
            if (entry.equalsIgnoreCase(longName) || entry.equalsIgnoreCase(shortName)) return true;
        }
        return false;
    }

    private void updateServiceStatus(TextView target) {
        boolean enabled = isServiceEnabled();
        boolean calibrated = getSharedPreferences(PREFS, MODE_PRIVATE)
                .getBoolean(KEY_CALIBRATED, false);
        target.setText("Служба доступности: " + (enabled ? "включена" : "выключена") +
                "\nОбласть даты: " + (calibrated ? "настроена" : "не настроена"));
    }

    @Override
    protected void onDestroy() {
        executor.shutdownNow();
        super.onDestroy();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
