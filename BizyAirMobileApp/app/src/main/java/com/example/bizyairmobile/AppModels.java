package com.example.bizyairmobile;

import android.net.Uri;
import org.json.JSONObject;
import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class AppModels {
    enum FieldType { IMAGE, TEXT, STRING, INT, FLOAT, BOOL, ENUM, JSON }

    static final class AppPreset {
        String appId;
        String webAppId;
        String name;
        String source;
        LinkedHashMap<String, Object> defaults = new LinkedHashMap<>();
        JSONObject rawJson;

        @Override public String toString() {
            String label = name == null || name.trim().isEmpty() ? "App " + appId : name;
            return label + "  ·  " + appId;
        }
    }

    static final class OptionItem {
        final String value;
        final String label;
        OptionItem(String value, String label) { this.value = value; this.label = label; }
        @Override public String toString() { return label == null ? value : label; }
    }

    static final class ParamField {
        String key;
        String label;
        FieldType type;
        Object defaultValue;
        String stringValue = "";
        boolean boolValue;
        int intValue;
        double floatValue;
        List<OptionItem> options = new ArrayList<>();
        Uri localUri;
        String remoteValue = "";
        String localName = "";
        int sortIndex;

        String displayValue() {
            if (localUri != null) return localName == null || localName.isEmpty() ? "已选择本地图片" : localName;
            if (remoteValue != null && !remoteValue.isEmpty()) return "默认远程图片";
            return "未选择";
        }
    }

    static final class ResultItem {
        String url;
        String mediaType;
        String previewUrl;
        String previewMediaType;
        File file;
        File previewFile;
    }

    static LinkedHashMap<String, Object> jsonObjectToMap(JSONObject obj) {
        LinkedHashMap<String, Object> map = new LinkedHashMap<>();
        if (obj == null) return map;
        java.util.Iterator<String> it = obj.keys();
        while (it.hasNext()) {
            String k = it.next();
            Object value = obj.opt(k);
            map.put(k, value);
        }
        return map;
    }

    static JSONObject mapToJson(Map<String, Object> map) throws Exception {
        JSONObject obj = new JSONObject();
        for (Map.Entry<String, Object> e : map.entrySet()) obj.put(e.getKey(), e.getValue());
        return obj;
    }
}
