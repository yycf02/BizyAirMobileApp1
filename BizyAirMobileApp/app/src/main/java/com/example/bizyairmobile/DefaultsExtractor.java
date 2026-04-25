package com.example.bizyairmobile;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class DefaultsExtractor {
    private DefaultsExtractor() {}

    static AppModels.AppPreset extractFromCommunityHtml(String html, String communityAppId) throws Exception {
        if (html == null || html.trim().isEmpty()) return null;
        ArrayList<Candidate> candidates = new ArrayList<>();

        Pattern next = Pattern.compile("<script[^>]*id=[\\\"']__NEXT_DATA__[\\\"'][^>]*>(.*?)</script>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
        Matcher m = next.matcher(html);
        while (m.find()) {
            try { collectFromObject(new JSONObject(m.group(1)), candidates); } catch (Exception ignored) {}
        }

        collectScriptPayloads(html, candidates);
        if (candidates.isEmpty()) return null;
        Candidate best = candidates.get(0);
        for (Candidate c : candidates) if (score(c, communityAppId) > score(best, communityAppId)) best = c;
        if (best.inputValues == null || best.inputValues.length() == 0) return null;

        AppModels.AppPreset p = new AppModels.AppPreset();
        p.appId = communityAppId;
        p.webAppId = best.webAppId == null || best.webAppId.isEmpty() ? communityAppId : best.webAppId;
        p.name = "App " + communityAppId;
        p.source = "community";
        p.defaults = AppModels.jsonObjectToMap(best.inputValues);
        return p;
    }

    static AppModels.AppPreset extractFromAppInfo(JSONObject info, String appId) {
        if (info == null) return null;
        JSONObject root = info.optJSONObject("app");
        if (root == null) root = info;
        AppModels.AppPreset p = new AppModels.AppPreset();
        p.appId = firstNonEmpty(root.optString("app_id", ""), root.optString("bizy_model_id", ""), appId, root.optString("id", ""));
        p.webAppId = firstNonEmpty(root.optString("web_app_id", ""), root.optString("version_id", ""), root.optString("id", ""), p.appId);
        p.name = firstNonEmpty(root.optString("name", ""), "App " + p.appId);
        p.source = "api";

        JSONObject direct = root.optJSONObject("api_example_input_values");
        if (direct == null) direct = root.optJSONObject("input_values");
        if (direct != null) p.defaults = AppModels.jsonObjectToMap(direct);
        if (!p.defaults.isEmpty()) return p;

        JSONArray nodes = root.optJSONArray("input_nodes");
        if (nodes == null) nodes = info.optJSONArray("input_nodes");
        if (nodes == null) nodes = root.optJSONArray("nodes");
        if (nodes == null) nodes = info.optJSONArray("nodes");
        if (nodes != null) {
            for (int i = 0; i < nodes.length(); i++) collectDefaultsFromNode(nodes.opt(i), p.defaults);
        }
        return p.defaults.isEmpty() ? null : p;
    }

    private static void collectDefaultsFromNode(Object value, LinkedHashMap<String, Object> out) {
        if (value instanceof JSONObject) {
            JSONObject obj = (JSONObject) value;
            String key = firstNonEmpty(obj.optString("variable_name", ""), obj.optString("key", ""), obj.optString("name", ""));
            if (!key.isEmpty()) {
                Object def = null;
                String[] names = {"default", "default_value", "value", "input_value"};
                for (String n : names) if (obj.has(n)) { def = obj.opt(n); break; }
                if (def != null && !(def instanceof JSONObject) && !(def instanceof JSONArray)) out.put(key, def);
            }
            java.util.Iterator<String> it = obj.keys();
            while (it.hasNext()) collectDefaultsFromNode(obj.opt(it.next()), out);
        } else if (value instanceof JSONArray) {
            JSONArray arr = (JSONArray) value;
            for (int i = 0; i < arr.length(); i++) collectDefaultsFromNode(arr.opt(i), out);
        }
    }

    private static void collectScriptPayloads(String text, List<Candidate> out) {
        String[] anchors = {"JSON.stringify", "payload", "body", "data"};
        for (String anchor : anchors) {
            int pos = 0;
            while (pos >= 0 && pos < text.length()) {
                pos = text.indexOf(anchor, pos);
                if (pos < 0) break;
                int brace = text.indexOf('{', pos);
                if (brace < 0) break;
                String chunk = extractBalanced(text, brace, '{', '}');
                if (chunk != null && chunk.contains("input_values") && chunk.contains("web_app_id")) {
                    try {
                        JSONObject obj = new JSONObject(chunk);
                        JSONObject iv = obj.optJSONObject("input_values");
                        if (iv != null) out.add(new Candidate(obj.optString("web_app_id", ""), iv));
                    } catch (Exception ignored) {}
                }
                pos = Math.max(pos + anchor.length(), brace + 1);
            }
        }
    }

    private static void collectFromObject(Object obj, List<Candidate> out) {
        if (obj instanceof JSONObject) {
            JSONObject jo = (JSONObject) obj;
            JSONObject iv = jo.optJSONObject("input_values");
            if (iv == null) iv = jo.optJSONObject("inputValues");
            String web = firstNonEmpty(jo.optString("web_app_id", ""), jo.optString("webAppId", ""), jo.optString("version_id", ""), jo.optString("versionId", ""), jo.optString("id", ""));
            if (iv != null && iv.length() > 0) out.add(new Candidate(web, iv));
            java.util.Iterator<String> it = jo.keys();
            while (it.hasNext()) collectFromObject(jo.opt(it.next()), out);
        } else if (obj instanceof JSONArray) {
            JSONArray a = (JSONArray) obj;
            for (int i = 0; i < a.length(); i++) collectFromObject(a.opt(i), out);
        }
    }

    private static int score(Candidate c, String appId) {
        int s = 0;
        if (c.inputValues != null) s += c.inputValues.length() * 10;
        if (c.webAppId != null && !c.webAppId.isEmpty()) s += 25;
        if (appId != null && appId.equals(c.webAppId)) s += 5;
        return s;
    }

    static String extractBalanced(String text, int start, char open, char close) {
        int depth = 0;
        boolean inString = false;
        char quote = 0;
        boolean esc = false;
        for (int i = start; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (inString) {
                if (esc) esc = false;
                else if (ch == '\\') esc = true;
                else if (ch == quote) inString = false;
                continue;
            }
            if (ch == '\"' || ch == '\'') { inString = true; quote = ch; continue; }
            if (ch == open) depth++;
            else if (ch == close) {
                depth--;
                if (depth == 0) return text.substring(start, i + 1);
            }
        }
        return null;
    }

    static String firstNonEmpty(String... vals) {
        if (vals == null) return "";
        for (String v : vals) if (v != null && !v.trim().isEmpty()) return v.trim();
        return "";
    }

    private static final class Candidate {
        final String webAppId;
        final JSONObject inputValues;
        Candidate(String webAppId, JSONObject inputValues) { this.webAppId = webAppId; this.inputValues = inputValues; }
    }
}
