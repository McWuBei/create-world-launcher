package com.launcher;

import com.google.gson.*;
import java.io.*;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public class Downloader {
    private static final String BMCLAPI_ROOT = "https://bmclapi2.bangbang93.com";
    private static final String FABRIC_META   = "https://meta.fabricmc.net";
    private static final String MODRINTH_API  = "https://api.modrinth.com/v2";
    private static final String MODRINTH_UA   = "CreateWorldLauncher/0.1.0-beta (https://github.com/McWuBei/create-world-launcher)";
    private static final int MAX_RETRY   = 3;
    private static final int CONCURRENCY = 16;

    private final HttpClient http = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(Duration.ofSeconds(15))
            .build();
    private final Gson gson = new Gson();
    private final Path gameDir;

    public Downloader(Path gameDir) {
        this.gameDir = gameDir;
    }

    // ==================== 版本清单 ====================

    public JsonObject fetchVersionManifest() throws Exception {
        return gson.fromJson(getString(BMCLAPI_ROOT + "/mc/game/version_manifest_v2.json"), JsonObject.class);
    }

    public List<String> fetchAllVersions(boolean showSnapshots) throws Exception {
        JsonObject manifest = fetchVersionManifest();
        JsonArray versions = manifest.getAsJsonArray("versions");
        List<String> out = new ArrayList<>();
        if (versions != null) {
            for (JsonElement el : versions) {
                JsonObject v = el.getAsJsonObject();
                String type = v.get("type").getAsString();
                if (!showSnapshots && !"release".equals(type)) continue;
                if ("old_beta".equals(type) || "old_alpha".equals(type)) continue;
                out.add(v.get("id").getAsString());
            }
        }
        return out;
    }

    // ==================== 下载原版 / 依赖 / 资源 ====================

    public void downloadVersion(String versionId, Consumer<String> progress) throws Exception {
        JsonObject versionJson = resolveVersion(versionId);
        Path versionDir = gameDir.resolve("versions").resolve(versionId);
        Files.createDirectories(versionDir);
        Files.writeString(versionDir.resolve(versionId + ".json"), gson.toJson(versionJson));

        List<DownloadTask> tasks = new ArrayList<>();
        JsonObject downloads = versionJson.getAsJsonObject("downloads");
        if (downloads != null && downloads.has("client")) {
            tasks.add(task(downloads.getAsJsonObject("client"), versionDir.resolve(versionId + ".jar")));
        }
        collectLibraries(versionJson.getAsJsonArray("libraries"), tasks);

        if (versionJson.has("assetIndex")) {
            JsonObject ai = versionJson.getAsJsonObject("assetIndex");
            String assetId = ai.get("id").getAsString();
            Path indexFile = gameDir.resolve("assets").resolve("indexes").resolve(assetId + ".json");
            downloadOne(task(ai, indexFile));
            collectAssets(indexFile, assetId, tasks);
        }

        progress.accept("共 " + tasks.size() + " 个文件待下载（并发 " + CONCURRENCY + "）");
        executeDownloads(tasks, progress);

        progress.accept("正在解压 Natives...");
        extractNatives(versionJson, versionId);
        progress.accept("版本 " + versionId + " 下载并解压完成");
    }

    private JsonObject resolveVersion(String versionId) throws Exception {
        JsonObject json = fetchVersionJson(versionId);
        if (json.has("inheritsFrom")) {
            JsonObject parent = resolveVersion(json.get("inheritsFrom").getAsString());
            json = mergeVersion(parent, json);
        }
        return json;
    }

    private JsonObject fetchVersionJson(String versionId) throws Exception {
        Path localJson = gameDir.resolve("versions").resolve(versionId).resolve(versionId + ".json");

        boolean isSubVersion = versionId.startsWith("fabric-loader-")
                || versionId.startsWith("quilt-loader-")
                || versionId.startsWith("forge-")
                || versionId.startsWith("neoforge-")
                || versionId.contains("-forge-")
                || versionId.contains("-neoforge-");

        if (isSubVersion && Files.exists(localJson)) {
            try {
                String content = Files.readString(localJson);
                if (!content.isBlank()) {
                    return gson.fromJson(content, JsonObject.class);
                }
            } catch (Exception ignored) {
            }
        }

        try {
            return gson.fromJson(
                    getString(BMCLAPI_ROOT + "/version/" + versionId + "/json"),
                    JsonObject.class);
        } catch (Exception e) {
            if (Files.exists(localJson)) {
                try {
                    String content = Files.readString(localJson);
                    if (!content.isBlank()) {
                        return gson.fromJson(content, JsonObject.class);
                    }
                } catch (Exception ignored) {
                }
            }
            throw e;
        }
    }

    private JsonObject mergeVersion(JsonObject parent, JsonObject child) {
        JsonObject merged = parent.deepCopy();
        for (Map.Entry<String, JsonElement> e : child.entrySet()) {
            String k = e.getKey();
            if (k.equals("libraries") || k.equals("arguments") || k.equals("inheritsFrom")) continue;
            merged.add(k, e.getValue());
        }
        JsonArray libs = new JsonArray();
        Set<String> seen = new HashSet<>();
        if (child.has("libraries")) {
            for (JsonElement el : child.getAsJsonArray("libraries")) {
                if (seen.add(libKey(el.getAsJsonObject()))) libs.add(el);
            }
        }
        if (parent.has("libraries")) {
            for (JsonElement el : parent.getAsJsonArray("libraries")) {
                if (seen.add(libKey(el.getAsJsonObject()))) libs.add(el);
            }
        }
        merged.add("libraries", libs);

        if (parent.has("arguments") || child.has("arguments")) {
            JsonObject p = parent.has("arguments") ? parent.getAsJsonObject("arguments") : new JsonObject();
            JsonObject c = child.has("arguments") ? child.getAsJsonObject("arguments") : new JsonObject();
            JsonObject out = new JsonObject();
            for (String k : new String[]{"game", "jvm"}) {
                JsonArray arr = new JsonArray();
                if (p.has(k)) p.getAsJsonArray(k).forEach(arr::add);
                if (c.has(k)) c.getAsJsonArray(k).forEach(arr::add);
                if (arr.size() > 0) out.add(k, arr);
            }
            merged.add("arguments", out);
        }
        return merged;
    }

    private String libKey(JsonObject lib) {
        if (!lib.has("name")) return "";
        String name = lib.get("name").getAsString();
        String[] parts = name.split(":");
        if (parts.length >= 4) return parts[0] + ":" + parts[1] + ":" + parts[3];
        if (parts.length >= 2) return parts[0] + ":" + parts[1];
        return name;
    }

    private void collectLibraries(JsonArray libraries, List<DownloadTask> tasks) {
        if (libraries == null) return;
        for (JsonElement el : libraries) {
            JsonObject lib = el.getAsJsonObject();
            if (!rulesAllow(lib)) continue;
            JsonObject downloads = lib.getAsJsonObject("downloads");
            if (downloads != null) {
                if (downloads.has("artifact")) {
                    JsonObject art = downloads.getAsJsonObject("artifact");
                    tasks.add(task(art, gameDir.resolve("libraries").resolve(art.get("path").getAsString())));
                }
                if (downloads.has("classifiers") && lib.has("natives")) {
                    String clsKey = nativesClassifierKey(lib);
                    JsonObject cls = downloads.getAsJsonObject("classifiers");
                    if (clsKey != null && cls.has(clsKey)) {
                        JsonObject art = cls.getAsJsonObject(clsKey);
                        tasks.add(task(art, gameDir.resolve("libraries").resolve(art.get("path").getAsString())));
                    }
                }
            } else if (lib.has("name")) {
                String mavenPath = mavenPath(lib.get("name").getAsString());
                if (mavenPath != null) {
                    String baseUrl = lib.has("url") && !lib.get("url").isJsonNull()
                            ? lib.get("url").getAsString()
                            : "https://libraries.minecraft.net/";
                    if (baseUrl.isBlank()) baseUrl = "https://libraries.minecraft.net/";
                    if (!baseUrl.endsWith("/")) baseUrl += "/";
                    Path target = gameDir.resolve("libraries").resolve(mavenPath);
                    tasks.add(new DownloadTask(rewriteUrl(baseUrl + mavenPath), target, null));
                }
            }
        }
    }

    private static String mavenPath(String name) {
        String[] parts = name.split(":");
        if (parts.length < 3) return null;
        String group = parts[0].replace('.', '/');
        String artifact = parts[1];
        String version = parts[2];
        String classifier = parts.length > 3 ? "-" + parts[3] : "";
        return group + "/" + artifact + "/" + version + "/" + artifact + "-" + version + classifier + ".jar";
    }

    private String nativesClassifierKey(JsonObject lib) {
        String osType = currentOsType();
        JsonObject natives = lib.getAsJsonObject("natives");
        if (!natives.has(osType)) return null;
        String arch = System.getProperty("os.arch", "").contains("64") ? "64" : "32";
        return natives.get(osType).getAsString().replace("${arch}", arch);
    }

    private void collectAssets(Path indexFile, String assetId, List<DownloadTask> tasks) throws Exception {
        JsonObject idx = gson.fromJson(Files.readString(indexFile), JsonObject.class);
        JsonObject objects = idx.getAsJsonObject("objects");
        if (objects == null) return;
        boolean virtual = idx.has("virtual") && idx.get("virtual").getAsBoolean();
        boolean mapToResources = idx.has("map_to_resources") && idx.get("map_to_resources").getAsBoolean();

        for (Map.Entry<String, JsonElement> e : objects.entrySet()) {
            String hash = e.getValue().getAsJsonObject().get("hash").getAsString();
            String prefix = hash.substring(0, 2);
            String url = BMCLAPI_ROOT + "/assets/" + prefix + "/" + hash;
            Path objTarget = gameDir.resolve("assets").resolve("objects").resolve(prefix).resolve(hash);
            tasks.add(new DownloadTask(url, objTarget, hash));
            if (virtual || mapToResources) {
                Path base = mapToResources ? gameDir.resolve("resources") : gameDir.resolve("assets").resolve("virtual").resolve(assetId);
                tasks.add(new DownloadTask(url, base.resolve(e.getKey()), hash));
            }
        }
    }

    private boolean rulesAllow(JsonObject lib) {
        JsonArray rules = lib.getAsJsonArray("rules");
        if (rules == null) return true;
        String osType = currentOsType();
        String arch   = System.getProperty("os.arch", "");
        boolean allowed = false;
        for (JsonElement el : rules) {
            JsonObject rule = el.getAsJsonObject();
            boolean match = true;
            if (rule.has("os")) {
                JsonObject os = rule.getAsJsonObject("os");
                if (os.has("name") && !os.get("name").getAsString().equals(osType)) match = false;
                if (os.has("arch") && !os.get("arch").getAsString().equals(arch)) match = false;
            }
            if (rule.has("features")) match = false;
            if (match) allowed = "allow".equals(rule.get("action").getAsString());
        }
        return allowed;
    }

    private void executeDownloads(List<DownloadTask> tasks, Consumer<String> progress) throws Exception {
        Map<Path, DownloadTask> unique = new LinkedHashMap<>();
        for (DownloadTask t : tasks) unique.putIfAbsent(t.target, t);
        List<DownloadTask> todo = new ArrayList<>();
        for (DownloadTask t : unique.values()) if (!isDone(t)) todo.add(t);
        if (todo.isEmpty()) return;

        AtomicInteger done = new AtomicInteger();
        int total = todo.size();
        ExecutorService pool = Executors.newFixedThreadPool(CONCURRENCY);
        List<Future<?>> futures = new ArrayList<>();
        try {
            for (DownloadTask t : todo) {
                futures.add(pool.submit(() -> {
                    try {
                        downloadOne(t);
                    } catch (Exception ex) {
                        throw new RuntimeException(ex);
                    }
                    int d = done.incrementAndGet();
                    synchronized (progress) {
                        progress.accept("下载进度 " + d + "/" + total);
                    }
                }));
            }
            for (Future<?> f : futures) f.get();
        } finally {
            pool.shutdownNow();
        }
    }

    private boolean isDone(DownloadTask t) {
        try {
            if (!Files.exists(t.target) || Files.size(t.target) == 0) return false;
            return t.sha1 == null || verifySha1(t.target, t.sha1);
        } catch (Exception e) {
            return false;
        }
    }

    private void downloadOne(DownloadTask t) throws Exception {
        if (isDone(t)) return;
        Exception last = null;
        for (int attempt = 1; attempt <= MAX_RETRY; attempt++) {
            try {
                Files.createDirectories(t.target.getParent());
                Path tmp = t.target.resolveSibling(t.target.getFileName() + ".tmp");
                HttpRequest req = HttpRequest.newBuilder(URI.create(t.url)).timeout(Duration.ofMinutes(5)).build();
                HttpResponse<InputStream> resp = http.send(req, HttpResponse.BodyHandlers.ofInputStream());
                if (resp.statusCode() / 100 != 2) throw new IOException("HTTP " + resp.statusCode() + " -> " + t.url);
                try (InputStream in = resp.body()) {
                    Files.copy(in, tmp, StandardCopyOption.REPLACE_EXISTING);
                }
                if (t.sha1 != null && !verifySha1(tmp, t.sha1)) throw new IOException("SHA1 mismatch: " + t.url);
                try {
                    Files.move(tmp, t.target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException ex) {
                    Files.move(tmp, t.target, StandardCopyOption.REPLACE_EXISTING);
                }
                return;
            } catch (Exception ex) {
                last = ex;
                if (attempt < MAX_RETRY) Thread.sleep(500L * attempt);
            }
        }
        throw new IOException("下载失败: " + t.url, last);
    }

    private String getString(String url) throws Exception {
        Exception last = null;
        for (int i = 1; i <= MAX_RETRY; i++) {
            try {
                HttpResponse<String> resp = http.send(
                        HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(30)).build(),
                        HttpResponse.BodyHandlers.ofString());
                if (resp.statusCode() / 100 != 2) throw new IOException("HTTP " + resp.statusCode() + " -> " + url);
                return resp.body();
            } catch (Exception e) {
                last = e;
                if (i < MAX_RETRY) Thread.sleep(500L * i);
            }
        }
        throw new IOException("请求失败: " + url, last);
    }

    /** Modrinth 请求需要 User-Agent 头 */
    private String getModrinthString(String url) throws Exception {
        Exception last = null;
        for (int i = 1; i <= MAX_RETRY; i++) {
            try {
                HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                        .timeout(Duration.ofSeconds(30))
                        .header("User-Agent", MODRINTH_UA)
                        .header("Accept", "application/json")
                        .GET()
                        .build();
                HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
                if (resp.statusCode() / 100 != 2) {
                    throw new IOException("HTTP " + resp.statusCode() + " -> " + url);
                }
                return resp.body();
            } catch (Exception e) {
                last = e;
                if (i < MAX_RETRY) Thread.sleep(500L * i);
            }
        }
        throw new IOException("Modrinth 请求失败: " + url, last);
    }

    private DownloadTask task(JsonObject meta, Path target) {
        return new DownloadTask(rewriteUrl(meta.get("url").getAsString()), target,
                meta.has("sha1") ? meta.get("sha1").getAsString() : null);
    }

    private String rewriteUrl(String url) {
        // 不重写 Fabric Maven 和 Modrinth CDN
        return url.replace("https://launchermeta.mojang.com", BMCLAPI_ROOT)
                .replace("https://piston-meta.mojang.com", BMCLAPI_ROOT)
                .replace("https://piston-data.mojang.com", BMCLAPI_ROOT)
                .replace("https://launcher.mojang.com", BMCLAPI_ROOT)
                .replace("https://libraries.minecraft.net", BMCLAPI_ROOT + "/maven")
                .replace("https://resources.download.minecraft.net", BMCLAPI_ROOT + "/assets");
    }

    private boolean verifySha1(Path file, String expected) {
        try (InputStream in = Files.newInputStream(file)) {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) md.update(buf, 0, n);
            StringBuilder sb = new StringBuilder();
            for (byte b : md.digest()) sb.append(String.format("%02x", b));
            return sb.toString().equalsIgnoreCase(expected);
        } catch (Exception e) {
            return false;
        }
    }

    private String currentOsType() {
        String os = System.getProperty("os.name").toLowerCase();
        return os.contains("win") ? "windows" : os.contains("mac") ? "osx" : "linux";
    }

    // ==================== Natives 解压 ====================

    public void extractNatives(JsonObject versionJson, String versionId) throws Exception {
        Path nativesDir = gameDir.resolve("versions").resolve(versionId).resolve("natives");
        Files.createDirectories(nativesDir);
        JsonArray libs = versionJson.getAsJsonArray("libraries");
        if (libs == null) return;
        for (JsonElement el : libs) {
            JsonObject lib = el.getAsJsonObject();
            if (!rulesAllow(lib)) continue;
            JsonObject downloads = lib.getAsJsonObject("downloads");
            if (downloads == null || !downloads.has("classifiers") || !lib.has("natives")) continue;
            String clsKey = nativesClassifierKey(lib);
            JsonObject cls = downloads.getAsJsonObject("classifiers");
            if (clsKey == null || !cls.has(clsKey)) continue;
            String path = cls.getAsJsonObject(clsKey).get("path").getAsString();
            Path jarPath = gameDir.resolve("libraries").resolve(path);
            if (!Files.exists(jarPath)) continue;
            Set<String> excludes = new HashSet<>();
            if (lib.has("extract") && lib.getAsJsonObject("extract").has("exclude")) {
                for (JsonElement ex : lib.getAsJsonObject("extract").getAsJsonArray("exclude")) excludes.add(ex.getAsString());
            }
            try (ZipInputStream zis = new ZipInputStream(Files.newInputStream(jarPath))) {
                ZipEntry entry;
                while ((entry = zis.getNextEntry()) != null) {
                    if (entry.isDirectory()) continue;
                    String name = entry.getName();
                    boolean skip = false;
                    for (String ex : excludes) { if (name.startsWith(ex)) { skip = true; break; } }
                    if (skip) continue;
                    if (!(name.endsWith(".dll") || name.endsWith(".so") || name.endsWith(".dylib"))) continue;
                    String fileName = name.substring(name.lastIndexOf('/') + 1);
                    Files.copy(zis, nativesDir.resolve(fileName), StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
    }

    // ==================== Fabric 安装 ====================

    public String installFabric(String mcVersion, Consumer<String> progress) throws Exception {
        Path parentDir = gameDir.resolve("versions").resolve(mcVersion);
        if (!Files.exists(parentDir.resolve(mcVersion + ".jar"))) {
            progress.accept("未检测到原版 " + mcVersion + "，先下载原版");
            downloadVersion(mcVersion, progress);
        }

        progress.accept("正在获取 Fabric 加载器列表...");
        String loadersJson = getString(FABRIC_META + "/v2/versions/loader/" + mcVersion);
        JsonArray loaders = JsonParser.parseString(loadersJson).getAsJsonArray();
        if (loaders.size() == 0) throw new IOException("没有适用于 " + mcVersion + " 的 Fabric 加载器");
        String loaderVersion = loaders.get(0).getAsJsonObject().getAsJsonObject("loader").get("version").getAsString();
        progress.accept("使用 Fabric 加载器: " + loaderVersion);

        String fabricId = "fabric-loader-" + loaderVersion + "-" + mcVersion;
        Path versionDir = gameDir.resolve("versions").resolve(fabricId);
        Files.createDirectories(versionDir);

        progress.accept("正在下载 Fabric profile...");
        String profileUrl = FABRIC_META + "/v2/versions/loader/" + mcVersion + "/" + loaderVersion + "/profile/json";
        JsonObject profile = JsonParser.parseString(getString(profileUrl)).getAsJsonObject();

        JsonObject parent = resolveVersion(mcVersion);
        JsonObject merged = mergeVersion(parent, profile);
        merged.addProperty("id", fabricId);
        Files.writeString(versionDir.resolve(fabricId + ".json"), gson.toJson(merged));

        List<DownloadTask> tasks = new ArrayList<>();
        collectLibraries(merged.getAsJsonArray("libraries"), tasks);
        progress.accept("Fabric 依赖库 " + tasks.size() + " 个");
        executeDownloads(tasks, progress);

        Path parentClientJar = parentDir.resolve(mcVersion + ".jar");
        Path fabricJar = versionDir.resolve(fabricId + ".jar");
        if (Files.exists(parentClientJar) && !Files.exists(fabricJar)) {
            Files.copy(parentClientJar, fabricJar);
        }

        progress.accept("正在解压 Natives...");
        extractNatives(merged, fabricId);
        progress.accept("Fabric 安装完成: " + fabricId);
        return fabricId;
    }

    // ==================== Modrinth 模组搜索与下载（不依赖 mcdl） ====================

    private static String enc(String s) {
        return URLEncoder.encode(s == null ? "" : s, StandardCharsets.UTF_8).replace("+", "%20");
    }

    public List<JsonObject> searchMods(String query, String mcVersion, String loader) throws Exception {
        List<String> facets = new ArrayList<>();
        facets.add("[\"project_type:mod\"]");
        if (mcVersion != null && !mcVersion.isBlank()) {
            facets.add("[\"versions:" + mcVersion + "\"]");
        }
        if (loader != null && !loader.isBlank() && !"any".equalsIgnoreCase(loader)) {
            facets.add("[\"categories:" + loader + "\"]");
        }
        String facetsParam = "[" + String.join(",", facets) + "]";
        String url = MODRINTH_API + "/search?query=" + enc(query) + "&limit=20&facets=" + enc(facetsParam);

        JsonObject root = JsonParser.parseString(getModrinthString(url)).getAsJsonObject();
        JsonArray hits = root.getAsJsonArray("hits");
        List<JsonObject> out = new ArrayList<>();
        if (hits != null) {
            for (JsonElement el : hits) {
                if (el.isJsonObject()) out.add(el.getAsJsonObject());
            }
        }
        return out;
    }

    public List<JsonObject> getModVersions(String projectId, String mcVersion, String loader) throws Exception {
        StringBuilder url = new StringBuilder(MODRINTH_API)
                .append("/project/").append(enc(projectId)).append("/version");
        List<String> params = new ArrayList<>();
        if (mcVersion != null && !mcVersion.isBlank()) {
            params.add("game_versions=" + enc("[\"" + mcVersion + "\"]"));
        }
        if (loader != null && !loader.isBlank() && !"any".equalsIgnoreCase(loader)) {
            params.add("loaders=" + enc("[\"" + loader + "\"]"));
        }
        if (!params.isEmpty()) {
            url.append("?").append(String.join("&", params));
        }
        JsonArray arr = JsonParser.parseString(getModrinthString(url.toString())).getAsJsonArray();
        List<JsonObject> out = new ArrayList<>();
        if (arr != null) {
            for (JsonElement el : arr) {
                if (el.isJsonObject()) out.add(el.getAsJsonObject());
            }
        }
        return out;
    }

    public void downloadModFromModrinth(JsonObject fileObj, Consumer<String> progress) throws Exception {
        String url = jsonStr(fileObj, "url");
        String fileName = jsonStr(fileObj, "filename");
        if (url.isBlank() || fileName.isBlank()) {
            throw new IOException("Modrinth 文件信息不完整");
        }
        String sha1 = null;
        if (fileObj.has("hashes") && fileObj.get("hashes").isJsonObject()) {
            JsonObject h = fileObj.getAsJsonObject("hashes");
            if (h.has("sha1") && !h.get("sha1").isJsonNull()) {
                sha1 = h.get("sha1").getAsString();
            }
        }

        Path modsDir = gameDir.resolve("mods");
        Files.createDirectories(modsDir);
        Path target = modsDir.resolve(fileName);

        progress.accept("正在下载模组: " + fileName);
        downloadOne(new DownloadTask(url, target, sha1));
        progress.accept("模组已保存: " + target);
    }

    // ==================== 资源包搜索与下载（Modrinth 公开 API） ====================

    public List<JsonObject> searchResourcePacks(String query, String mcVersion) throws Exception {
        List<String> facets = new ArrayList<>();
        facets.add("[\"project_type:resourcepack\"]");
        if (mcVersion != null && !mcVersion.isBlank()) {
            facets.add("[\"versions:" + mcVersion + "\"]");
        }
        String facetsParam = "[" + String.join(",", facets) + "]";
        String url = MODRINTH_API + "/search?query=" + enc(query) + "&limit=20&facets=" + enc(facetsParam);

        JsonObject root = JsonParser.parseString(getModrinthString(url)).getAsJsonObject();
        JsonArray hits = root.getAsJsonArray("hits");
        List<JsonObject> out = new ArrayList<>();
        if (hits != null) {
            for (JsonElement el : hits) {
                if (el.isJsonObject()) out.add(el.getAsJsonObject());
            }
        }
        return out;
    }

    public void downloadResourcePackFromModrinth(JsonObject fileObj, Consumer<String> progress) throws Exception {
        String url = jsonStr(fileObj, "url");
        String fileName = jsonStr(fileObj, "filename");
        if (url.isBlank() || fileName.isBlank()) {
            throw new IOException("Modrinth 资源包文件信息不完整");
        }
        String sha1 = null;
        if (fileObj.has("hashes") && fileObj.get("hashes").isJsonObject()) {
            JsonObject h = fileObj.getAsJsonObject("hashes");
            if (h.has("sha1") && !h.get("sha1").isJsonNull()) {
                sha1 = h.get("sha1").getAsString();
            }
        }

        Path rpDir = gameDir.resolve("resourcepacks");
        Files.createDirectories(rpDir);
        Path target = rpDir.resolve(fileName);

        progress.accept("正在下载资源包: " + fileName);
        downloadOne(new DownloadTask(url, target, sha1));
        progress.accept("资源包已保存: " + target);
    }

    // ==================== 兼容旧接口 / 直链模组 ====================

    public void downloadModFromUrl(String url, String fileName, Consumer<String> progress) throws Exception {
        Path modsDir = gameDir.resolve("mods");
        Files.createDirectories(modsDir);
        Path target = modsDir.resolve(fileName);
        progress.accept("正在下载模组: " + fileName);
        downloadOne(new DownloadTask(url, target, null));
        progress.accept("模组已保存: " + target);
    }

    private static String jsonStr(JsonObject obj, String key) {
        if (obj == null || !obj.has(key) || obj.get(key).isJsonNull()) return "";
        try {
            return obj.get(key).getAsString();
        } catch (Exception e) {
            return "";
        }
    }

    private static final class DownloadTask {
        final String url;
        final Path target;
        final String sha1;

        DownloadTask(String url, Path target, String sha1) {
            this.url = url;
            this.target = target;
            this.sha1 = sha1;
        }
    }
}