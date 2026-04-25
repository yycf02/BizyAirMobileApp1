package com.example.bizyairmobile;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

final class AppStorage {
    private static final String PREF = "bizyair_mobile_settings";
    private static final String KEY_API = "api_key";
    private static final String KEY_APPS = "custom_apps_json";
    private static final String KEY_LAST_APP = "last_app_id";

    private AppStorage() {}

    static String getApiKey(Context c) { return prefs(c).getString(KEY_API, ""); }
    static void setApiKey(Context c, String apiKey) { prefs(c).edit().putString(KEY_API, apiKey == null ? "" : apiKey.trim()).apply(); }
    static String getLastAppId(Context c) { return prefs(c).getString(KEY_LAST_APP, ""); }
    static void setLastAppId(Context c, String appId) { prefs(c).edit().putString(KEY_LAST_APP, appId == null ? "" : appId).apply(); }

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences(PREF, Context.MODE_PRIVATE); }

    static List<AppModels.AppPreset> loadAllApps(Context c) {
        ArrayList<AppModels.AppPreset> out = new ArrayList<>();
        out.addAll(loadDefaultApps(c));
        out.addAll(loadCustomApps(c));
        return out;
    }

    static List<AppModels.AppPreset> loadDefaultApps(Context c) {
        ArrayList<AppModels.AppPreset> out = new ArrayList<>();
        try {
            String text = readAsset(c, "default_apps.json");
            JSONArray arr = new JSONArray(text);
            for (int i = 0; i < arr.length(); i++) out.add(parsePreset(arr.getJSONObject(i)));
        } catch (Exception ignored) {}
        return out;
    }

    static List<AppModels.AppPreset> loadCustomApps(Context c) {
        ArrayList<AppModels.AppPreset> out = new ArrayList<>();
        try {
            String text = prefs(c).getString(KEY_APPS, "[]");
            JSONArray arr = new JSONArray(text);
            for (int i = 0; i < arr.length(); i++) out.add(parsePreset(arr.getJSONObject(i)));
        } catch (Exception ignored) {}
        return out;
    }

    static void addOrReplaceCustomApp(Context c, AppModels.AppPreset app) {
        ArrayList<AppModels.AppPreset> list = new ArrayList<>(loadCustomApps(c));
        boolean replaced = false;
        for (int i = 0; i < list.size(); i++) {
            if (safe(list.get(i).appId).equals(safe(app.appId))) {
                list.set(i, app);
                replaced = true;
                break;
            }
        }
        if (!replaced) list.add(app);
        saveCustomApps(c, list);
    }

    static void saveCustomApps(Context c, List<AppModels.AppPreset> list) {
        try {
            JSONArray arr = new JSONArray();
            for (AppModels.AppPreset app : list) arr.put(toJson(app));
            prefs(c).edit().putString(KEY_APPS, arr.toString()).apply();
        } catch (Exception ignored) {}
    }

    static AppModels.AppPreset parsePreset(JSONObject obj) throws Exception {
        AppModels.AppPreset p = new AppModels.AppPreset();
        p.rawJson = obj;
        p.appId = obj.optString("app_id", obj.optString("id", ""));
        p.webAppId = obj.optString("web_app_id", obj.optString("version_id", p.appId));
        p.name = obj.optString("name", "App " + p.appId);
        p.source = obj.optString("source", "manual");
        JSONObject defaults = obj.optJSONObject("api_example_input_values");
        if (defaults == null) defaults = obj.optJSONObject("input_values");
        if (defaults != null) p.defaults = AppModels.jsonObjectToMap(defaults);
        return p;
    }

    static JSONObject toJson(AppModels.AppPreset p) throws Exception {
        JSONObject obj = new JSONObject();
        obj.put("app_id", p.appId == null ? "" : p.appId);
        obj.put("web_app_id", p.webAppId == null || p.webAppId.isEmpty() ? p.appId : p.webAppId);
        obj.put("name", p.name == null ? "" : p.name);
        obj.put("source", p.source == null ? "manual" : p.source);
        obj.put("api_example_input_values", AppModels.mapToJson(p.defaults));
        return obj;
    }

    static String readAsset(Context c, String name) throws Exception {
        InputStream is = c.getAssets().open(name);
        BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = br.readLine()) != null) sb.append(line).append('\n');
        br.close();
        return sb.toString();
    }

    private static String safe(String s) { return s == null ? "" : s; }
}
