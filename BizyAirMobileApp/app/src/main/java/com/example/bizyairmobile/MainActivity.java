package com.example.bizyairmobile;

import android.Manifest;
import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.webkit.MimeTypeMap;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONObject;
import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private static final int PICK_IMAGE_REQUEST = 5001;
    private static final int REQ_PERMS = 6001;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();

    private LinearLayout root;
    private LinearLayout formContainer;
    private LinearLayout resultsContainer;
    private Spinner appSpinner;
    private EditText apiKeyEdit;
    private EditText addAppEdit;
    private TextView statusText;
    private ProgressBar progressBar;
    private Button generateButton;
    private Button stopButton;

    private final ArrayList<AppModels.AppPreset> apps = new ArrayList<>();
    private final ArrayList<AppModels.ParamField> fields = new ArrayList<>();
    private final Map<AppModels.ParamField, View> valueViews = new LinkedHashMap<>();
    private AppModels.AppPreset currentApp;
    private AppModels.ParamField pendingImageField;
    private volatile boolean cancelled = false;
    private volatile String runningTaskId = "";

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestMediaPermissionIfNeeded();
        buildUi();
        loadSettingsAndApps();
    }

    @Override protected void onDestroy() {
        io.shutdownNow();
        super.onDestroy();
    }

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(14), dp(16), dp(24));
        root.setBackgroundColor(Color.rgb(246, 247, 251));
        scroll.addView(root, new ScrollView.LayoutParams(-1, -2));
        setContentView(scroll);

        TextView title = text("BizyAir Mobile", 26, true);
        root.addView(title);
        TextView sub = text("安卓端复刻 BizyAir 生成流程：选 App、填参数、上传图片、生成并下载结果。", 13, false);
        sub.setTextColor(Color.rgb(100, 104, 119));
        root.addView(sub, lp(-1, -2, 0, 4, 0, 12));

        LinearLayout settingsCard = card();
        root.addView(settingsCard, lp(-1, -2, 0, 0, 0, 12));
        settingsCard.addView(text("账号与 App", 18, true));
        apiKeyEdit = input("Bearer API Key", false, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        settingsCard.addView(apiKeyEdit, lp(-1, -2, 0, 8, 0, 6));

        LinearLayout apiRow = row();
        Button saveApi = button("保存 Key");
        saveApi.setOnClickListener(v -> {
            AppStorage.setApiKey(this, apiKeyEdit.getText().toString());
            toast("API Key 已保存");
        });
        Button myApps = button("同步我的 App");
        myApps.setOnClickListener(v -> syncMyApps());
        apiRow.addView(saveApi, new LinearLayout.LayoutParams(0, dp(44), 1));
        apiRow.addView(myApps, new LinearLayout.LayoutParams(0, dp(44), 1));
        settingsCard.addView(apiRow, lp(-1, -2, 0, 0, 0, 10));

        appSpinner = new Spinner(this);
        settingsCard.addView(appSpinner, lp(-1, dp(48), 0, 2, 0, 8));

        addAppEdit = input("输入社区 App ID，例如 51150", false, InputType.TYPE_CLASS_NUMBER);
        settingsCard.addView(addAppEdit, lp(-1, -2, 0, 2, 0, 6));
        LinearLayout addRow = row();
        Button addCommunity = button("添加/刷新社区 App");
        addCommunity.setOnClickListener(v -> addCommunityApp());
        Button rawApp = button("空白高级 JSON");
        rawApp.setOnClickListener(v -> addBlankJsonApp());
        addRow.addView(addCommunity, new LinearLayout.LayoutParams(0, dp(44), 1));
        addRow.addView(rawApp, new LinearLayout.LayoutParams(0, dp(44), 1));
        settingsCard.addView(addRow);

        LinearLayout formCard = card();
        root.addView(formCard, lp(-1, -2, 0, 0, 0, 12));
        formCard.addView(text("生成参数", 18, true));
        formContainer = new LinearLayout(this);
        formContainer.setOrientation(LinearLayout.VERTICAL);
        formCard.addView(formContainer);

        LinearLayout actionCard = card();
        root.addView(actionCard, lp(-1, -2, 0, 0, 0, 12));
        generateButton = button("Generate Now");
        generateButton.setTextSize(16);
        generateButton.setOnClickListener(v -> startGenerate());
        stopButton = button("停止任务");
        stopButton.setEnabled(false);
        stopButton.setOnClickListener(v -> stopTask());
        LinearLayout actionRow = row();
        actionRow.addView(generateButton, new LinearLayout.LayoutParams(0, dp(52), 2));
        actionRow.addView(stopButton, new LinearLayout.LayoutParams(0, dp(52), 1));
        actionCard.addView(actionRow);
        progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(1000);
        actionCard.addView(progressBar, lp(-1, dp(12), 0, 10, 0, 8));
        statusText = text("准备就绪", 13, false);
        statusText.setTextColor(Color.rgb(88, 92, 105));
        actionCard.addView(statusText);

        LinearLayout resultCard = card();
        root.addView(resultCard, lp(-1, -2, 0, 0, 0, 12));
        resultCard.addView(text("结果", 18, true));
        resultsContainer = new LinearLayout(this);
        resultsContainer.setOrientation(LinearLayout.VERTICAL);
        resultCard.addView(resultsContainer);
    }

    private void loadSettingsAndApps() {
        apiKeyEdit.setText(AppStorage.getApiKey(this));
        refreshAppList();
    }

    private void refreshAppList() {
        apps.clear();
        apps.addAll(AppStorage.loadAllApps(this));
        ArrayAdapter<AppModels.AppPreset> adapter = new ArrayAdapter<AppModels.AppPreset>(this, android.R.layout.simple_spinner_item, apps);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        appSpinner.setAdapter(adapter);
        String last = AppStorage.getLastAppId(this);
        int selected = 0;
        for (int i = 0; i < apps.size(); i++) if (safe(apps.get(i).appId).equals(last)) selected = i;
        if (!apps.isEmpty()) appSpinner.setSelection(selected);
        appSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (position >= 0 && position < apps.size()) {
                    currentApp = apps.get(position);
                    AppStorage.setLastAppId(MainActivity.this, currentApp.appId);
                    buildForm(currentApp);
                }
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });
    }

    private void buildForm(AppModels.AppPreset app) {
        fields.clear();
        valueViews.clear();
        formContainer.removeAllViews();
        if (app == null) return;
        TextView appInfo = text("当前：" + app.name + "  ·  web_app_id=" + app.webAppId, 13, false);
        appInfo.setTextColor(Color.rgb(88, 92, 105));
        formContainer.addView(appInfo, lp(-1, -2, 0, 6, 0, 8));

        if (app.defaults == null || app.defaults.isEmpty()) {
            AppModels.ParamField raw = new AppModels.ParamField();
            raw.key = "__RAW_JSON__";
            raw.label = "高级 input_values JSON";
            raw.type = AppModels.FieldType.JSON;
            raw.stringValue = "{\n  \n}";
            fields.add(raw);
            formContainer.addView(fieldView(raw));
            return;
        }
        int idx = 0;
        for (Map.Entry<String, Object> e : app.defaults.entrySet()) {
            AppModels.ParamField f = inferField(e.getKey(), e.getValue(), idx++);
            fields.add(f);
            formContainer.addView(fieldView(f));
        }
    }

    private AppModels.ParamField inferField(String key, Object value, int index) {
        AppModels.ParamField f = new AppModels.ParamField();
        f.key = key;
        f.label = prettyLabel(key);
        f.defaultValue = value;
        f.sortIndex = index;
        String lower = key == null ? "" : key.toLowerCase(Locale.US);
        String tail = keyTail(lower);
        String s = value == null || value == JSONObject.NULL ? "" : String.valueOf(value);

        String forced = forcedDropdownKind(lower, f.label.toLowerCase(Locale.US));
        if (forced != null) {
            f.type = AppModels.FieldType.ENUM;
            addPresetOptions(f, forced, s);
            f.stringValue = chooseInitialOption(f, s);
        } else if (isImageParam(lower, tail)) {
            f.type = AppModels.FieldType.IMAGE;
            f.remoteValue = s;
        } else if (tail.contains("prompt") || lower.contains(".prompt") || lower.contains("text_prompt")) {
            f.type = AppModels.FieldType.TEXT;
            f.stringValue = s;
        } else if (value instanceof Boolean) {
            f.type = AppModels.FieldType.BOOL;
            f.boolValue = (Boolean) value;
        } else if (value instanceof Number) {
            double d = ((Number) value).doubleValue();
            boolean intLike = Math.abs(d - Math.rint(d)) < 0.000001 && !lower.contains("scale") && !lower.contains("strength") && !lower.contains("float");
            if (intLike) { f.type = AppModels.FieldType.INT; f.intValue = (int) Math.round(d); }
            else { f.type = AppModels.FieldType.FLOAT; f.floatValue = d; }
        } else if (isLikelyInt(lower)) {
            f.type = AppModels.FieldType.STRING;
            f.stringValue = s;
        } else {
            f.type = AppModels.FieldType.STRING;
            f.stringValue = s;
        }
        return f;
    }

    private View fieldView(AppModels.ParamField f) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, dp(8), 0, dp(8));
        TextView label = text(f.label, 14, true);
        label.setTextColor(Color.rgb(38, 42, 55));
        box.addView(label);
        TextView key = text(f.key, 11, false);
        key.setTextColor(Color.rgb(132, 137, 150));
        box.addView(key, lp(-1, -2, 0, 1, 0, 5));

        View input;
        switch (f.type) {
            case IMAGE:
                LinearLayout imageBox = new LinearLayout(this);
                imageBox.setOrientation(LinearLayout.VERTICAL);
                Button pick = button(f.displayValue());
                pick.setGravity(Gravity.CENTER_VERTICAL | Gravity.LEFT);
                pick.setOnClickListener(v -> pickImage(f));
                Button clear = button("清除本地图片，使用默认远程图");
                clear.setOnClickListener(v -> { f.localUri = null; f.localName = ""; pick.setText(f.displayValue()); });
                imageBox.addView(pick, lp(-1, dp(46), 0, 0, 0, 6));
                imageBox.addView(clear, lp(-1, dp(40), 0, 0, 0, 0));
                input = imageBox;
                valueViews.put(f, pick);
                break;
            case TEXT:
            case JSON:
                EditText multi = input("", true, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
                multi.setMinLines(f.type == AppModels.FieldType.JSON ? 7 : 4);
                multi.setGravity(Gravity.TOP | Gravity.START);
                multi.setText(f.stringValue);
                input = multi;
                valueViews.put(f, multi);
                break;
            case BOOL:
                Switch sw = new Switch(this);
                sw.setText(f.boolValue ? "开启" : "关闭");
                sw.setChecked(f.boolValue);
                sw.setOnCheckedChangeListener((buttonView, isChecked) -> sw.setText(isChecked ? "开启" : "关闭"));
                input = sw;
                valueViews.put(f, sw);
                break;
            case INT:
                EditText intIn = input("0", false, InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_SIGNED);
                intIn.setText(String.valueOf(f.intValue));
                input = intIn;
                valueViews.put(f, intIn);
                break;
            case FLOAT:
                EditText floatIn = input("0.0", false, InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_SIGNED | InputType.TYPE_NUMBER_FLAG_DECIMAL);
                floatIn.setText(String.valueOf(f.floatValue));
                input = floatIn;
                valueViews.put(f, floatIn);
                break;
            case ENUM:
                Spinner spinner = new Spinner(this);
                ArrayAdapter<AppModels.OptionItem> ad = new ArrayAdapter<AppModels.OptionItem>(this, android.R.layout.simple_spinner_item, f.options);
                ad.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
                spinner.setAdapter(ad);
                int sel = 0;
                for (int i = 0; i < f.options.size(); i++) if (safe(f.options.get(i).value).equals(f.stringValue)) sel = i;
                spinner.setSelection(sel);
                input = spinner;
                valueViews.put(f, spinner);
                break;
            default:
                EditText strIn = input("", false, InputType.TYPE_CLASS_TEXT);
                strIn.setText(f.stringValue);
                input = strIn;
                valueViews.put(f, strIn);
        }
        box.addView(input, lp(-1, -2, 0, 0, 0, 0));
        return box;
    }

    private void pickImage(AppModels.ParamField f) {
        pendingImageField = f;
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/*");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(intent, PICK_IMAGE_REQUEST);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == PICK_IMAGE_REQUEST && resultCode == RESULT_OK && data != null && data.getData() != null && pendingImageField != null) {
            Uri uri = data.getData();
            try { getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION); } catch (Exception ignored) {}
            pendingImageField.localUri = uri;
            pendingImageField.localName = BizyAirApi.displayName(getContentResolver(), uri);
            View v = valueViews.get(pendingImageField);
            if (v instanceof Button) ((Button) v).setText(pendingImageField.displayValue());
            pendingImageField = null;
        }
    }

    private void addCommunityApp() {
        String appId = addAppEdit.getText().toString().trim();
        if (appId.isEmpty()) { toast("先输入社区 App ID"); return; }
        String apiKey = apiKeyEdit.getText().toString().trim();
        setBusy(true, "读取社区 App 默认参数…", 80);
        io.execute(() -> {
            try {
                BizyAirApi api = new BizyAirApi(apiKey);
                AppModels.AppPreset preset = null;
                try { preset = api.fetchCommunityDefaults(appId); } catch (Exception ignored) {}
                if ((preset == null || preset.defaults.isEmpty()) && !apiKey.isEmpty()) {
                    try { preset = api.fetchAppInfoAsPreset(appId); } catch (Exception ignored) {}
                }
                if (preset == null) {
                    preset = new AppModels.AppPreset();
                    preset.appId = appId;
                    preset.webAppId = appId;
                    preset.name = "App " + appId + "（高级 JSON）";
                    preset.source = "manual";
                }
                AppModels.AppPreset finalPreset = preset;
                main.post(() -> {
                    AppStorage.addOrReplaceCustomApp(this, finalPreset);
                    setBusy(false, "已添加/刷新 App：" + finalPreset.appId, 0);
                    refreshAppList();
                    selectApp(finalPreset.appId);
                });
            } catch (Exception e) {
                main.post(() -> setBusy(false, "添加失败：" + e.getMessage(), 0));
            }
        });
    }

    private void addBlankJsonApp() {
        String appId = addAppEdit.getText().toString().trim();
        if (appId.isEmpty()) { toast("先输入 web_app_id / App ID"); return; }
        AppModels.AppPreset p = new AppModels.AppPreset();
        p.appId = appId;
        p.webAppId = appId;
        p.name = "App " + appId + "（高级 JSON）";
        p.source = "manual";
        AppStorage.addOrReplaceCustomApp(this, p);
        refreshAppList();
        selectApp(appId);
    }

    private void syncMyApps() {
        String apiKey = apiKeyEdit.getText().toString().trim();
        if (apiKey.isEmpty()) { toast("先填写 API Key"); return; }
        AppStorage.setApiKey(this, apiKey);
        setBusy(true, "同步我的 BizyAir App…", 80);
        io.execute(() -> {
            try {
                BizyAirApi api = new BizyAirApi(apiKey);
                List<AppModels.AppPreset> mine = api.fetchMyApps();
                for (AppModels.AppPreset app : mine) AppStorage.addOrReplaceCustomApp(this, app);
                main.post(() -> {
                    setBusy(false, "已同步 " + mine.size() + " 个 App", 0);
                    refreshAppList();
                });
            } catch (Exception e) {
                main.post(() -> setBusy(false, "同步失败：" + e.getMessage(), 0));
            }
        });
    }

    private void selectApp(String appId) {
        for (int i = 0; i < apps.size(); i++) if (safe(apps.get(i).appId).equals(appId)) { appSpinner.setSelection(i); break; }
    }

    private void startGenerate() {
        String apiKey = apiKeyEdit.getText().toString().trim();
        if (apiKey.isEmpty()) { toast("请先填写 API Key"); return; }
        if (currentApp == null) { toast("请选择 App"); return; }
        AppStorage.setApiKey(this, apiKey);
        cancelled = false;
        runningTaskId = "";
        resultsContainer.removeAllViews();
        setBusy(true, "准备提交任务…", 20);
        io.execute(() -> {
            try {
                BizyAirApi api = new BizyAirApi(apiKey);
                JSONObject inputValues = buildPayload(api);
                updateStatus("创建 AI 任务中…", 420);
                runningTaskId = api.runApp(currentApp.webAppId == null || currentApp.webAppId.isEmpty() ? currentApp.appId : currentApp.webAppId, inputValues);
                updateStatus("任务已提交：" + runningTaskId, 500);

                int poll = 0;
                while (!cancelled) {
                    JSONObject detail = api.taskDetail(runningTaskId);
                    String status = detail.optString("status", "");
                    String norm = status.trim().toLowerCase(Locale.US);
                    poll++;
                    if (isQueued(norm)) updateStatus("云端排队中：" + status, Math.min(600, 520 + poll * 10));
                    else if (isRunning(norm)) updateStatus("云端生成中：" + status, Math.min(900, 620 + poll * 15));
                    else updateStatus("任务状态：" + status, Math.min(880, 600 + poll * 10));

                    if (isSuccess(norm)) {
                        updateStatus("获取结果文件中…", 930);
                        JSONObject outputs = api.taskOutputs(runningTaskId);
                        File outDir = new File(getExternalFilesDir(null), "BizyAir_Result");
                        List<AppModels.ResultItem> items = api.extractResultItems(outputs, outDir);
                        if (items.isEmpty()) throw new RuntimeException("任务成功，但没有解析到结果链接");
                        int total = 0;
                        for (AppModels.ResultItem item : items) { total++; if (item.previewUrl != null && !item.previewUrl.isEmpty()) total++; }
                        int step = 0;
                        for (AppModels.ResultItem item : items) {
                            step++;
                            updateStatus("下载结果文件 " + step + "/" + total + "…", Math.min(990, 940 + step * 50 / Math.max(total, 1)));
                            api.downloadToFile(item.url, item.file);
                            if (item.previewUrl != null && !item.previewUrl.isEmpty()) {
                                step++;
                                updateStatus("下载预览图 " + step + "/" + total + "…", Math.min(990, 940 + step * 50 / Math.max(total, 1)));
                                api.downloadToFile(item.previewUrl, item.previewFile);
                            }
                        }
                        main.post(() -> {
                            setBusy(false, "完成：已下载 " + items.size() + " 个结果", 1000);
                            showResults(items);
                        });
                        return;
                    }
                    if (isFailed(norm)) throw new RuntimeException(extractTaskError(detail));
                    Thread.sleep(2500);
                }
                if (runningTaskId != null && !runningTaskId.isEmpty()) api.interruptTask(runningTaskId);
                main.post(() -> setBusy(false, "任务已停止", 0));
            } catch (Exception e) {
                main.post(() -> setBusy(false, "失败：" + e.getMessage(), 0));
            }
        });
    }

    private JSONObject buildPayload(BizyAirApi api) throws Exception {
        if (fields.size() == 1 && fields.get(0).type == AppModels.FieldType.JSON) {
            EditText raw = (EditText) valueViews.get(fields.get(0));
            return new JSONObject(raw.getText().toString());
        }
        JSONObject payload = new JSONObject();
        int imageCount = 0;
        for (AppModels.ParamField f : fields) if (f.type == AppModels.FieldType.IMAGE && f.localUri != null) imageCount++;
        int uploaded = 0;
        for (AppModels.ParamField f : fields) {
            switch (f.type) {
                case IMAGE:
                    if (f.localUri != null) {
                        uploaded++;
                        updateStatus("上传输入图 " + uploaded + "/" + Math.max(imageCount, 1) + "…", 80 + uploaded * 270 / Math.max(imageCount, 1));
                        payload.put(f.key, api.uploadImage(this, f.localUri));
                    } else if (f.remoteValue != null && !f.remoteValue.trim().isEmpty()) {
                        payload.put(f.key, f.remoteValue.trim());
                    } else {
                        throw new RuntimeException(f.label + " 缺少图片");
                    }
                    break;
                case TEXT:
                case STRING:
                    payload.put(f.key, ((EditText) valueViews.get(f)).getText().toString());
                    break;
                case INT:
                    payload.put(f.key, Integer.parseInt(((EditText) valueViews.get(f)).getText().toString().trim()));
                    break;
                case FLOAT:
                    payload.put(f.key, Double.parseDouble(((EditText) valueViews.get(f)).getText().toString().trim()));
                    break;
                case BOOL:
                    payload.put(f.key, ((Switch) valueViews.get(f)).isChecked());
                    break;
                case ENUM:
                    Spinner sp = (Spinner) valueViews.get(f);
                    AppModels.OptionItem opt = (AppModels.OptionItem) sp.getSelectedItem();
                    payload.put(f.key, opt == null ? "" : opt.value);
                    break;
                default:
                    payload.put(f.key, String.valueOf(f.defaultValue == null ? "" : f.defaultValue));
            }
        }
        return payload;
    }

    private void stopTask() {
        cancelled = true;
        setBusy(true, "正在停止任务…", progressBar.getProgress());
    }

    private void updateStatus(String text, int progress) {
        main.post(() -> setBusy(true, text, progress));
    }

    private void setBusy(boolean busy, String text, int progress) {
        generateButton.setEnabled(!busy);
        stopButton.setEnabled(busy);
        if (progress >= 0) progressBar.setProgress(progress);
        if (text != null) statusText.setText(text);
    }

    private void showResults(List<AppModels.ResultItem> items) {
        resultsContainer.removeAllViews();
        for (int i = 0; i < items.size(); i++) {
            AppModels.ResultItem item = items.get(i);
            LinearLayout card = card();
            TextView title = text("结果 " + (i + 1) + " · " + item.mediaType, 15, true);
            card.addView(title);
            File preview = item.previewFile != null && item.previewFile.exists() ? item.previewFile : item.file;
            if (preview != null && preview.exists()) {
                ImageView img = new ImageView(this);
                img.setAdjustViewBounds(true);
                img.setScaleType(ImageView.ScaleType.CENTER_CROP);
                if ("video".equals(BizyAirApi.guessMediaType(preview.getName(), null))) {
                    try {
                        MediaMetadataRetriever r = new MediaMetadataRetriever();
                        r.setDataSource(preview.getAbsolutePath());
                        img.setImageBitmap(r.getFrameAtTime(0));
                        r.release();
                    } catch (Exception e) { img.setImageResource(android.R.drawable.ic_media_play); }
                } else if ("image".equals(BizyAirApi.guessMediaType(preview.getName(), null))) {
                    img.setImageBitmap(BitmapFactory.decodeFile(preview.getAbsolutePath()));
                } else {
                    img.setImageResource(android.R.drawable.ic_menu_gallery);
                }
                card.addView(img, lp(-1, dp(230), 0, 8, 0, 8));
            }
            TextView path = text(item.file == null ? item.url : item.file.getAbsolutePath(), 11, false);
            path.setTextColor(Color.rgb(110, 114, 126));
            card.addView(path);
            LinearLayout buttons = row();
            Button open = button("打开");
            open.setOnClickListener(v -> openFile(item.file));
            Button share = button("分享");
            share.setOnClickListener(v -> shareFile(item.file));
            buttons.addView(open, new LinearLayout.LayoutParams(0, dp(44), 1));
            buttons.addView(share, new LinearLayout.LayoutParams(0, dp(44), 1));
            card.addView(buttons, lp(-1, -2, 0, 8, 0, 0));
            resultsContainer.addView(card, lp(-1, -2, 0, 8, 0, 10));
        }
    }

    private void openFile(File file) {
        if (file == null || !file.exists()) { toast("文件不存在"); return; }
        Uri uri = ResultFileProvider.uriFor(this, file);
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setDataAndType(uri, mimeFor(file));
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try { startActivity(Intent.createChooser(intent, "打开结果")); }
        catch (Exception e) { toast("没有找到可打开此文件的应用"); }
    }

    private void shareFile(File file) {
        if (file == null || !file.exists()) { toast("文件不存在"); return; }
        Uri uri = ResultFileProvider.uriFor(this, file);
        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType(mimeFor(file));
        intent.putExtra(Intent.EXTRA_STREAM, uri);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        intent.setClipData(ClipData.newUri(getContentResolver(), "BizyAir result", uri));
        startActivity(Intent.createChooser(intent, "分享结果"));
    }

    private String mimeFor(File file) {
        String name = file.getName().toLowerCase(Locale.US);
        if (name.endsWith(".glb")) return "model/gltf-binary";
        if (name.endsWith(".gltf")) return "model/gltf+json";
        String ext = MimeTypeMap.getFileExtensionFromUrl(name);
        String mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
        return mime == null ? "application/octet-stream" : mime;
    }

    private static boolean isQueued(String s) { return s.equals("queued") || s.equals("pending") || s.equals("created") || s.equals("submitted") || s.equals("waiting"); }
    private static boolean isRunning(String s) { return s.equals("running") || s.equals("processing") || s.equals("executing") || s.equals("in_progress"); }
    private static boolean isSuccess(String s) { return s.equals("success") || s.equals("completed") || s.equals("done") || s.equals("succeeded"); }
    private static boolean isFailed(String s) { return s.equals("failed") || s.equals("error") || s.equals("canceled") || s.equals("cancelled"); }

    private static String extractTaskError(JSONObject detail) {
        String[] keys = {"error_msg", "error_message", "error", "message"};
        for (String k : keys) {
            String v = detail.optString(k, "");
            if (!v.isEmpty() && !"Ok".equalsIgnoreCase(v) && !"好的".equals(v) && !"NOT_ERROR".equals(v)) return v;
        }
        return "任务失败";
    }

    private String prettyLabel(String key) {
        String tail = keyTail(key == null ? "" : key);
        if (tail.equalsIgnoreCase("image")) return "加载图像";
        if (tail.equalsIgnoreCase("mask")) return "遮罩图像";
        if (tail.equalsIgnoreCase("prompt")) return "提示词";
        if (tail.equalsIgnoreCase("aspect_ratio")) return "比例";
        if (tail.equalsIgnoreCase("resolution")) return "分辨率";
        if (tail.equalsIgnoreCase("quality")) return "质量";
        if (tail.equalsIgnoreCase("mode")) return "模式";
        return tail.isEmpty() ? key : tail;
    }

    private static String keyTail(String key) {
        int dot = key.lastIndexOf('.');
        return dot >= 0 ? key.substring(dot + 1) : key;
    }

    private static boolean isImageParam(String lower, String tail) {
        if (tail.equals("image") || tail.equals("mask") || tail.equals("reference_image") || tail.equals("source_image")) return true;
        if (lower.contains("loadimage") || lower.contains("load_image") || lower.contains("loadmask")) return true;
        return lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".webp");
    }

    private static boolean isLikelyInt(String lower) { return lower.contains("seed") || lower.contains("steps") || lower.contains("width") || lower.contains("height"); }

    private static String forcedDropdownKind(String lower, String labelLower) {
        String merged = lower + " " + labelLower;
        if (merged.contains("step") || merged.contains("步数")) return null;
        if (merged.contains("quality") || merged.contains("质量") || merged.contains("品质") || merged.contains("清晰度")) return "quality";
        if (merged.contains("aspect_ratio") || merged.contains("aspectratio") || merged.endsWith("ratio") || merged.contains("比例")) return "aspect_ratio";
        if (merged.contains("resolution") || merged.contains("image_size") || merged.contains("分辨率")) return "resolution";
        if (merged.contains("operation") || merged.contains("task_type") || merged.contains("edit_type")) return "operation";
        if (merged.contains("mode") || merged.contains("模式")) return "mode";
        return null;
    }

    private void addPresetOptions(AppModels.ParamField f, String kind, String current) {
        if ("aspect_ratio".equals(kind)) addOptions(f, current, "auto", "1:1", "2:3", "3:4", "9:16", "3:2", "4:3", "16:9");
        else if ("resolution".equals(kind)) addOptions(f, current, "auto", "1K", "2K", "4K");
        else if ("mode".equals(kind)) addOptions(f, current, "third-party", "official");
        else if ("quality".equals(kind)) addOptions(f, current, "low", "medium", "high");
        else if ("operation".equals(kind)) addOptions(f, current, "generate", "edit", "style_transfer", "object_insertion");
        else addOptions(f, current, current);
    }

    private void addOptions(AppModels.ParamField f, String current, String... values) {
        boolean has = false;
        for (String v : values) {
            if (v == null || v.isEmpty()) continue;
            f.options.add(new AppModels.OptionItem(v, v));
            if (v.equals(current)) has = true;
        }
        if (current != null && !current.isEmpty() && !has) f.options.add(new AppModels.OptionItem(current, current));
    }

    private String chooseInitialOption(AppModels.ParamField f, String current) {
        if (current != null && !current.isEmpty()) return current;
        return f.options.isEmpty() ? "" : f.options.get(0).value;
    }

    private void requestMediaPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO}, REQ_PERMS);
        }
    }

    private LinearLayout card() {
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setPadding(dp(14), dp(14), dp(14), dp(14));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.WHITE);
        bg.setCornerRadius(dp(18));
        v.setBackground(bg);
        return v;
    }

    private LinearLayout row() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setShowDividers(LinearLayout.SHOW_DIVIDER_MIDDLE);
        return r;
    }

    private TextView text(String s, int sp, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(Color.rgb(23, 26, 35));
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        t.setLineSpacing(dp(2), 1.0f);
        return t;
    }

    private EditText input(String hint, boolean multi, int type) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setTextSize(14);
        e.setSingleLine(!multi);
        e.setInputType(type);
        e.setImeOptions(multi ? EditorInfo.IME_ACTION_NONE : EditorInfo.IME_ACTION_DONE);
        e.setPadding(dp(12), dp(8), dp(12), dp(8));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.rgb(247, 248, 252));
        bg.setStroke(dp(1), Color.rgb(226, 229, 238));
        bg.setCornerRadius(dp(12));
        e.setBackground(bg);
        return e;
    }

    private Button button(String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.rgb(79, 70, 229));
        bg.setCornerRadius(dp(14));
        b.setBackground(bg);
        return b;
    }

    private LinearLayout.LayoutParams lp(int w, int h, int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.setMargins(dp(l), dp(t), dp(r), dp(b));
        return p;
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }
    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
    private static String safe(String s) { return s == null ? "" : s; }
}
