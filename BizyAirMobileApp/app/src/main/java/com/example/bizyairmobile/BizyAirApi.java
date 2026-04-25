package com.example.bizyairmobile;

import android.content.ContentResolver;
import android.content.Context;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.database.Cursor;
import android.webkit.MimeTypeMap;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import android.util.Base64;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

final class BizyAirApi {
    private static final String BASE_URL = "https://api.bizyair.cn";
    private final String apiKey;

    BizyAirApi(String apiKey) {
        this.apiKey = apiKey == null ? "" : apiKey.trim();
    }

    AppModels.AppPreset fetchCommunityDefaults(String appId) throws Exception {
        String url = "https://bizyair.cn/community/app/" + encode(appId);
        Map<String, String> h = new LinkedHashMap<>(); h.put("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"); h.put("Referer", "https://bizyair.cn/");
        String html = requestText(url, "GET", null, h, 45_000);
        return DefaultsExtractor.extractFromCommunityHtml(html, appId);
    }

    List<AppModels.AppPreset> fetchMyApps() throws Exception {
        String[] paths = {
                "/x/v1/bizy_models/my?current=1&page_size=100&keyword=&sort=Recently&model_types=LoRA&model_types=Controlnet&model_types=Checkpoint&model_types=VAE&model_types=UNet&model_types=CLIP&model_types=Upscaler&model_types=Detection&model_types=Other&model_types=Application&model_types=Workflow",
                "/x/v1/bizy_models/my?current=1&page_size=100&keyword=&sort=Recently&model_types=Application&model_types=Workflow"
        };
        Exception last = null;
        for (String p : paths) {
            try {
                JSONObject resp = apiRequest(p, "GET", null, null, 60_000);
                JSONArray rows = deepArray(resp, "data", "list");
                if (rows == null) continue;
                ArrayList<AppModels.AppPreset> apps = new ArrayList<>();
                for (int i = 0; i < rows.length(); i++) {
                    JSONObject row = rows.optJSONObject(i);
                    if (row == null) continue;
                    String type = row.optString("type", "");
                    if (!type.isEmpty() && !"Application".equals(type) && !"Workflow".equals(type)) continue;
                    String appId = firstNonEmpty(row.optString("bizy_model_id", ""), row.optString("app_id", ""), row.optString("id", ""));
                    if (appId.isEmpty()) continue;
                    String webId = "";
                    JSONArray versions = row.optJSONArray("versions");
                    if (versions != null && versions.length() > 0 && versions.optJSONObject(0) != null) webId = versions.optJSONObject(0).optString("id", "");
                    if (webId.isEmpty()) webId = firstNonEmpty(row.optString("version_id", ""), row.optString("id", ""), appId);
                    AppModels.AppPreset app = new AppModels.AppPreset();
                    app.appId = appId;
                    app.webAppId = webId;
                    app.name = row.optString("name", "App " + appId);
                    app.source = "my";
                    apps.add(app);
                }
                return apps;
            } catch (Exception e) { last = e; }
        }
        if (last != null) throw last;
        return new ArrayList<>();
    }

    AppModels.AppPreset fetchAppInfoAsPreset(String appId) throws Exception {
        String[] paths = {
                "/x/v1/webapp/" + encode(appId),
                "/x/v1/webapp/openapi/" + encode(appId),
                "/x/v1/webapp/openapi/info?app_id=" + encode(appId),
                "/x/v1/webapp/info?app_id=" + encode(appId)
        };
        Exception last = null;
        for (String path : paths) {
            try {
                JSONObject resp = apiRequest(path, "GET", null, null, 60_000);
                if (resp.optInt("code") == 20000) {
                    JSONObject data = resp.optJSONObject("data");
                    AppModels.AppPreset p = DefaultsExtractor.extractFromAppInfo(data == null ? resp : data, appId);
                    if (p != null) return p;
                }
            } catch (Exception e) { last = e; }
        }
        if (last != null) throw last;
        throw new RuntimeException("获取 App 信息失败：" + appId);
    }

    String uploadImage(Context context, Uri uri) throws Exception {
        ContentResolver resolver = context.getContentResolver();
        String name = displayName(resolver, uri);
        if (name == null || name.trim().isEmpty()) name = "bizyair_mobile_" + System.currentTimeMillis() + ".png";
        String type = resolver.getType(uri);
        if (type == null || type.trim().isEmpty()) type = guessMime(name);
        byte[] bytes = readAll(resolver.openInputStream(uri));
        JSONObject token = getUploadToken(name);
        String objectKey = ossPutWithSts(token, bytes, name, type);
        JSONObject committed = commitResource(objectKey, name);
        String url = committed.optString("url", "");
        if (!url.isEmpty()) return url;
        String committedKey = committed.optString("object_key", objectKey);
        return committedKey == null || committedKey.isEmpty() ? objectKey : committedKey;
    }

    JSONObject getUploadToken(String filename) throws Exception {
        JSONObject resp = apiRequest("/x/v1/upload/token?file_name=" + encode(filename) + "&file_type=inputs", "GET", null, null, 60_000);
        assertOk(resp, "获取上传凭证失败");
        return resp.getJSONObject("data");
    }

    JSONObject commitResource(String objectKey, String filename) throws Exception {
        JSONObject payload = new JSONObject();
        payload.put("name", filename);
        payload.put("object_key", objectKey);
        JSONObject resp = apiRequest("/x/v1/input_resource/commit", "POST", payload, null, 60_000);
        assertOk(resp, "提交资源失败");
        return resp.getJSONObject("data");
    }

    String runApp(String webAppId, JSONObject inputValues) throws Exception {
        JSONObject payload = new JSONObject();
        payload.put("web_app_id", Integer.parseInt(webAppId.trim()));
        payload.put("suppress_preview_output", false);
        payload.put("input_values", inputValues);
        Map<String, String> extra = new LinkedHashMap<>();
        extra.put("X-Bizyair-Task-Async", "enable");
        JSONObject resp = apiRequest("/w/v1/webapp/task/openapi/create", "POST", payload, extra, 60_000);
        String requestId = firstNonEmpty(resp.optString("requestId", ""), resp.optString("request_id", ""));
        JSONObject data = resp.optJSONObject("data");
        if (requestId.isEmpty() && data != null) requestId = firstNonEmpty(data.optString("requestId", ""), data.optString("request_id", ""), data.optString("id", ""));
        if (requestId.isEmpty()) throw new RuntimeException(extractError(resp, "创建异步任务失败"));
        return requestId;
    }

    JSONObject taskDetail(String requestId) throws Exception {
        JSONObject resp = apiRequest("/w/v1/webapp/task/openapi/detail?requestId=" + encode(requestId), "GET", null, null, 60_000);
        assertOk(resp, "查询任务状态失败");
        return resp.getJSONObject("data");
    }

    JSONObject taskOutputs(String requestId) throws Exception {
        JSONObject resp = apiRequest("/w/v1/webapp/task/openapi/outputs?requestId=" + encode(requestId), "GET", null, null, 60_000);
        assertOk(resp, "查询任务结果失败");
        return resp.getJSONObject("data");
    }

    void interruptTask(String requestId) {
        try { apiRequest("/w/v1/webapp/task/openapi/interrupt?requestId=" + encode(requestId), "PUT", null, null, 30_000); }
        catch (Exception ignored) {}
    }

    List<AppModels.ResultItem> extractResultItems(JSONObject outputsData, File outDir) {
        ArrayList<String> urls = new ArrayList<>();
        collectUrls(outputsData == null ? null : outputsData.opt("outputs"), urls, new HashSet<String>());
        if (urls.isEmpty()) collectUrls(outputsData, urls, new HashSet<String>());
        ArrayList<AppModels.ResultItem> raw = new ArrayList<>();
        for (int i = 0; i < urls.size(); i++) {
            String url = urls.get(i);
            AppModels.ResultItem item = new AppModels.ResultItem();
            item.url = url;
            item.mediaType = guessMediaType(url, null);
            item.file = buildResultPath(outDir, i + 1, url, item.mediaType);
            raw.add(item);
        }
        ArrayList<AppModels.ResultItem> models = new ArrayList<>();
        ArrayList<AppModels.ResultItem> images = new ArrayList<>();
        for (AppModels.ResultItem r : raw) {
            if ("model".equals(r.mediaType)) models.add(r);
            else if ("image".equals(r.mediaType)) images.add(r);
        }
        if (!models.isEmpty()) {
            int imgIndex = 0;
            for (AppModels.ResultItem model : models) {
                if (imgIndex < images.size()) {
                    AppModels.ResultItem prev = images.get(imgIndex++);
                    model.previewUrl = prev.url;
                    model.previewFile = prev.file;
                    model.previewMediaType = prev.mediaType;
                }
            }
        }
        return raw;
    }

    void downloadToFile(String url, File file) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setRequestMethod("GET");
        c.setConnectTimeout(120_000);
        c.setReadTimeout(120_000);
        c.setRequestProperty("Accept", "*/*");
        int code = c.getResponseCode();
        if (code < 200 || code >= 300) throw new RuntimeException("下载失败 HTTP " + code);
        if (file.getParentFile() != null) file.getParentFile().mkdirs();
        try (InputStream in = new BufferedInputStream(c.getInputStream()); OutputStream out = new BufferedOutputStream(new FileOutputStream(file))) {
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) >= 0) out.write(buf, 0, n);
        } finally { c.disconnect(); }
    }

    private String ossPutWithSts(JSONObject tokenData, byte[] data, String filename, String mime) throws Exception {
        JSONObject file = tokenData.optJSONObject("file");
        JSONObject storage = tokenData.optJSONObject("storage");
        if (file == null) file = new JSONObject();
        if (storage == null) storage = new JSONObject();
        String accessKeyId = firstNonEmpty(file.optString("access_key_id", ""), file.optString("accessKeyId", ""));
        String accessKeySecret = firstNonEmpty(file.optString("access_key_secret", ""), file.optString("accessKeySecret", ""));
        String securityToken = firstNonEmpty(file.optString("security_token", ""), file.optString("securityToken", ""));
        String objectKey = firstNonEmpty(file.optString("object_key", ""), file.optString("path", ""), file.optString("objectKey", ""));
        String bucket = storage.optString("bucket", "");
        if (accessKeyId.isEmpty() || accessKeySecret.isEmpty() || securityToken.isEmpty() || objectKey.isEmpty() || bucket.isEmpty()) {
            throw new RuntimeException("上传凭证字段不完整，无法上传到 OSS");
        }
        String endpoint = ossEndpoint(storage);
        String date = gmtDate();
        String canonicalHeaders = "x-oss-security-token:" + securityToken + "\n";
        String canonicalResource = "/" + bucket + "/" + objectKey;
        String stringToSign = "PUT\n\n" + mime + "\n" + date + "\n" + canonicalHeaders + canonicalResource;
        String signature = hmacSha1(accessKeySecret, stringToSign);
        String putUrl = endpoint.replaceAll("/+$", "") + "/" + encodePath(objectKey);

        HttpURLConnection c = (HttpURLConnection) new URL(putUrl).openConnection();
        c.setRequestMethod("PUT");
        c.setConnectTimeout(120_000);
        c.setReadTimeout(120_000);
        c.setDoOutput(true);
        c.setRequestProperty("Date", date);
        c.setRequestProperty("Content-Type", mime);
        c.setRequestProperty("x-oss-security-token", securityToken);
        c.setRequestProperty("Authorization", "OSS " + accessKeyId + ":" + signature);
        c.setRequestProperty("User-Agent", "BizyAir-Mobile-Bridge/1.0.0");
        c.setFixedLengthStreamingMode(data.length);
        try (OutputStream out = c.getOutputStream()) { out.write(data); }
        int code = c.getResponseCode();
        if (code < 200 || code >= 300) throw new RuntimeException("OSS 上传失败 HTTP " + code + ": " + readError(c));
        c.disconnect();
        return objectKey;
    }

    private JSONObject apiRequest(String path, String method, JSONObject payload, Map<String, String> extraHeaders, int timeoutMs) throws Exception {
        Map<String, String> headers = new LinkedHashMap<>();
        String value = apiKey.startsWith("Bearer ") ? apiKey : "Bearer " + apiKey;
        headers.put("Authorization", value);
        headers.put("Accept", "application/json");
        if (extraHeaders != null) headers.putAll(extraHeaders);
        return requestJson(BASE_URL + path, method, payload, headers, timeoutMs);
    }

    private static JSONObject requestJson(String url, String method, JSONObject payload, Map<String, String> headers, int timeoutMs) throws Exception {
        String text = requestText(url, method, payload == null ? null : payload.toString(), headers, timeoutMs);
        return new JSONObject(text);
    }

    private static String requestText(String url, String method, String body, Map<String, String> headers, int timeoutMs) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setRequestMethod(method);
        c.setConnectTimeout(timeoutMs);
        c.setReadTimeout(timeoutMs);
        c.setRequestProperty("User-Agent", "BizyAir-Mobile-Bridge/1.0.0");
        c.setRequestProperty("Accept", headers != null && headers.containsKey("Accept") ? headers.get("Accept") : "application/json");
        if (headers != null) for (Map.Entry<String, String> e : headers.entrySet()) c.setRequestProperty(e.getKey(), e.getValue());
        if (body != null) {
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            c.setFixedLengthStreamingMode(bytes.length);
            try (OutputStream out = c.getOutputStream()) { out.write(bytes); }
        }
        int code = c.getResponseCode();
        InputStream stream = code >= 200 && code < 300 ? c.getInputStream() : c.getErrorStream();
        String text = stream == null ? "" : new String(readAll(stream), StandardCharsets.UTF_8);
        c.disconnect();
        if (code < 200 || code >= 300) throw new RuntimeException("HTTP " + code + ": " + text);
        return text;
    }

    private static void assertOk(JSONObject resp, String fallback) throws Exception {
        if (resp != null && resp.optInt("code") == 20000 && resp.opt("data") != null) return;
        throw new RuntimeException(extractError(resp, fallback));
    }

    private static String extractError(JSONObject resp, String fallback) {
        if (resp == null) return fallback;
        String[] keys = {"error_msg", "error_message", "error", "message"};
        for (String k : keys) {
            String v = resp.optString(k, "");
            if (!v.isEmpty() && !"Ok".equalsIgnoreCase(v) && !"好的".equals(v)) return v;
        }
        return fallback;
    }

    static void collectUrls(Object data, List<String> urls, HashSet<String> seen) {
        if (data == null || data == JSONObject.NULL) return;
        if (data instanceof JSONObject) {
            JSONObject o = (JSONObject) data;
            String[] direct = {"object_url", "url", "src", "image_url", "image", "file_url", "download_url", "oss_url"};
            for (String k : direct) if (o.has(k)) addUrl(o.opt(k), urls, seen);
            java.util.Iterator<String> it = o.keys();
            while (it.hasNext()) collectUrls(o.opt(it.next()), urls, seen);
        } else if (data instanceof JSONArray) {
            JSONArray a = (JSONArray) data;
            for (int i = 0; i < a.length(); i++) collectUrls(a.opt(i), urls, seen);
        } else if (data instanceof String) addUrl(data, urls, seen);
    }

    private static void addUrl(Object v, List<String> urls, HashSet<String> seen) {
        String s = v == null ? "" : String.valueOf(v).trim();
        if (!s.startsWith("http://") && !s.startsWith("https://")) return;
        if (seen.add(s)) urls.add(s);
    }

    static String guessMediaType(String urlOrName, String contentType) {
        String ct = contentType == null ? "" : contentType.toLowerCase(Locale.US);
        if (ct.startsWith("image/")) return "image";
        if (ct.startsWith("video/")) return "video";
        if (ct.contains("gltf") || ct.contains("model/")) return "model";
        String s = urlOrName == null ? "" : urlOrName.toLowerCase(Locale.US).split("\\?")[0];
        if (s.endsWith(".mp4") || s.endsWith(".mov") || s.endsWith(".webm") || s.endsWith(".mkv") || s.endsWith(".avi")) return "video";
        if (s.endsWith(".glb") || s.endsWith(".gltf")) return "model";
        return "image";
    }

    private static File buildResultPath(File dir, int index, String url, String mediaType) {
        String ext = extensionFromUrl(url);
        if (ext.isEmpty()) ext = "video".equals(mediaType) ? ".mp4" : "model".equals(mediaType) ? ".glb" : ".png";
        return new File(dir, String.format(Locale.US, "result_%02d_%d%s", index, System.currentTimeMillis(), ext));
    }

    private static String extensionFromUrl(String url) {
        try {
            String path = new URL(url).getPath();
            int dot = path.lastIndexOf('.');
            if (dot >= 0 && dot > path.lastIndexOf('/')) return path.substring(dot).toLowerCase(Locale.US);
        } catch (Exception ignored) {}
        return "";
    }

    static String displayName(ContentResolver resolver, Uri uri) {
        String name = null;
        Cursor c = null;
        try {
            c = resolver.query(uri, null, null, null, null);
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) name = c.getString(idx);
            }
        } catch (Exception ignored) { }
        finally { if (c != null) c.close(); }
        if (name == null) name = uri.getLastPathSegment();
        return name == null ? "image.png" : name;
    }

    private static String guessMime(String name) {
        String ext = MimeTypeMap.getFileExtensionFromUrl(name);
        String mime = ext == null ? null : MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext.toLowerCase(Locale.US));
        return mime == null ? "application/octet-stream" : mime;
    }

    private static byte[] readAll(InputStream in) throws Exception {
        if (in == null) throw new RuntimeException("无法读取文件");
        try (InputStream input = in; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = input.read(buf)) >= 0) out.write(buf, 0, n);
            return out.toByteArray();
        }
    }

    private static String ossEndpoint(JSONObject storage) throws Exception {
        String endpoint = storage.optString("endpoint", "").trim();
        String bucket = storage.optString("bucket", "").trim();
        String region = storage.optString("region", "").trim();
        if (!endpoint.isEmpty()) {
            endpoint = endpoint.replace("https://", "").replace("http://", "").replaceAll("/+$", "");
            if (!bucket.isEmpty() && !endpoint.startsWith(bucket + ".")) return "https://" + bucket + "." + endpoint;
            return "https://" + endpoint;
        }
        if (bucket.isEmpty() || region.isEmpty()) throw new RuntimeException("上传凭证缺少 OSS endpoint/region/bucket");
        return region.startsWith("oss-") ? "https://" + bucket + "." + region + ".aliyuncs.com" : "https://" + bucket + ".oss-" + region + ".aliyuncs.com";
    }

    private static String gmtDate() {
        SimpleDateFormat fmt = new SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss 'GMT'", Locale.US);
        fmt.setTimeZone(TimeZone.getTimeZone("GMT"));
        return fmt.format(new Date());
    }

    private static String hmacSha1(String secret, String text) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA1");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA1"));
        byte[] digest = mac.doFinal(text.getBytes(StandardCharsets.UTF_8));
        return Base64.encodeToString(digest, Base64.NO_WRAP);
    }

    private static String encodePath(String path) throws Exception {
        StringBuilder sb = new StringBuilder();
        String[] parts = path.split("/", -1);
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) sb.append('/');
            sb.append(URLEncoder.encode(parts[i], "UTF-8").replace("+", "%20"));
        }
        return sb.toString();
    }

    private static String encode(String s) throws Exception { return URLEncoder.encode(s == null ? "" : s, "UTF-8").replace("+", "%20"); }

    private static String readError(HttpURLConnection c) {
        try { return new String(readAll(c.getErrorStream()), StandardCharsets.UTF_8); } catch (Exception e) { return ""; }
    }

    private static JSONArray deepArray(JSONObject obj, String first, String second) {
        if (obj == null) return null;
        JSONObject one = obj.optJSONObject(first);
        return one == null ? null : one.optJSONArray(second);
    }

    private static String firstNonEmpty(String... vals) {
        if (vals == null) return "";
        for (String v : vals) if (v != null && !v.trim().isEmpty()) return v.trim();
        return "";
    }
}
