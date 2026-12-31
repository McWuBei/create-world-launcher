package com.launcher;

import com.google.gson.*;
import java.nio.file.*;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

public class LaunchService {
    private final Path baseMcDir = Path.of(System.getProperty("user.home"), ".minecraft");
    private final Path gameDir;
    private String maxMemory = "2G";
    private String customJavaPath = "";

    public LaunchService(Path gameDir) {
        this.gameDir = gameDir;
    }

    public void setMaxMemory(String maxMem) {
        if (maxMem != null && !maxMem.isBlank()) this.maxMemory = maxMem.trim();
    }

    public void setCustomJavaPath(String path) {
        this.customJavaPath = path == null ? "" : path.trim();
    }

    public List<String> buildLaunchCommand(String versionId, String username, String uuid, String accessToken) throws Exception {
        Path versionDir = resolveVersionDir(versionId);
        JsonObject versionJson = JsonParser.parseString(
                Files.readString(versionDir.resolve(versionId + ".json"))).getAsJsonObject();

        String osType = currentOsType();
        Path natives = versionDir.resolve("natives");
        String classpath = buildClasspath(versionJson, versionDir, versionId, osType);
        Path librariesDir = resolveResourceDir("libraries");
        Path assetsDir = resolveResourceDir("assets");

        Map<String, String> ph = new HashMap<>();
        ph.put("${auth_player_name}", username);
        ph.put("${auth_uuid}", uuid);
        ph.put("${auth_access_token}", accessToken);
        ph.put("${auth_session}", "token:" + accessToken + ":" + uuid);
        ph.put("${clientid}", "");
        ph.put("${auth_xuid}", "");
        ph.put("${user_type}", "legacy");
        ph.put("${version_name}", versionId);
        ph.put("${version_type}", versionJson.has("type") ? versionJson.get("type").getAsString() : "release");
        ph.put("${game_directory}", gameDir.toAbsolutePath().toString());
        ph.put("${assets_root}", assetsDir.toAbsolutePath().toString());
        ph.put("${game_assets}", assetsDir.resolve("virtual/legacy").toAbsolutePath().toString());
        ph.put("${assets_index_name}", versionJson.has("assetIndex")
                ? versionJson.getAsJsonObject("assetIndex").get("id").getAsString() : "legacy");
        ph.put("${natives_directory}", natives.toAbsolutePath().toString());
        ph.put("${launcher_name}", "CWL");
        ph.put("${launcher_version}", "0.1.0");
        ph.put("${classpath}", classpath);
        ph.put("${classpath_separator}", System.getProperty("path.separator"));
        ph.put("${library_directory}", librariesDir.toAbsolutePath().toString());
        ph.put("${user_properties}", "{}");

        List<String> cmd = new ArrayList<>();
        cmd.add(javaPathFor(versionJson));
        cmd.add("-Xms512M");
        cmd.add("-Xmx" + maxMemory);
        cmd.add("-Dfile.encoding=UTF-8");
        cmd.add("-Dminecraft.launcher.brand=CWL");
        cmd.add("-Dminecraft.launcher.version=0.1.0");

        JsonObject arguments = versionJson.has("arguments") ? versionJson.getAsJsonObject("arguments") : null;
        boolean hasCp = false, hasLibPath = false;
        if (arguments != null && arguments.has("jvm")) {
            List<String> jvmArgs = collectArgs(arguments.getAsJsonArray("jvm"), ph, osType);
            for (String a : jvmArgs) {
                if (a.equals("-cp") || a.equals("-classpath")) hasCp = true;
                if (a.startsWith("-Djava.library.path")) hasLibPath = true;
            }
            cmd.addAll(jvmArgs);
        }
        if (!hasLibPath) cmd.add("-Djava.library.path=" + natives.toAbsolutePath());
        if (!hasCp) {
            cmd.add("-cp");
            cmd.add(classpath);
        }

        cmd.add(versionJson.has("mainClass")
                ? versionJson.get("mainClass").getAsString()
                : "net.minecraft.client.main.Main");

        if (arguments != null && arguments.has("game")) {
            cmd.addAll(collectArgs(arguments.getAsJsonArray("game"), ph, osType));
        } else if (versionJson.has("minecraftArguments")) {
            for (String token : versionJson.get("minecraftArguments").getAsString().split("\\s+")) {
                if (!token.isEmpty()) cmd.add(replacePlaceholders(token, ph));
            }
        }
        return cmd;
    }

    private Path resolveVersionDir(String versionId) {
        Path local = gameDir.resolve("versions").resolve(versionId);
        if (Files.isDirectory(local)) return local;
        Path base = baseMcDir.resolve("versions").resolve(versionId);
        if (Files.isDirectory(base)) return base;
        return local;
    }

    private Path resolveResourceDir(String name) {
        Path local = gameDir.resolve(name);
        if (Files.isDirectory(local)) return local;
        return baseMcDir.resolve(name);
    }

    private List<String> collectArgs(JsonArray arr, Map<String, String> ph, String osType) {
        List<String> out = new ArrayList<>();
        for (JsonElement el : arr) {
            if (el.isJsonPrimitive()) {
                out.add(replacePlaceholders(el.getAsString(), ph));
            } else if (el.isJsonObject()) {
                JsonObject obj = el.getAsJsonObject();
                if (!rulesMatch(obj.getAsJsonArray("rules"), osType)) continue;
                JsonElement v = obj.get("value");
                if (v.isJsonArray()) {
                    for (JsonElement e2 : v.getAsJsonArray()) {
                        out.add(replacePlaceholders(e2.getAsString(), ph));
                    }
                } else {
                    out.add(replacePlaceholders(v.getAsString(), ph));
                }
            }
        }
        return out;
    }

    private boolean rulesMatch(JsonArray rules, String osType) {
        if (rules == null) return true;
        boolean allowed = false;
        for (JsonElement el : rules) {
            JsonObject rule = el.getAsJsonObject();
            boolean match = true;
            if (rule.has("os")) {
                JsonObject os = rule.getAsJsonObject("os");
                if (os.has("name") && !os.get("name").getAsString().equals(osType)) match = false;
                if (os.has("arch") && !os.get("arch").getAsString().equals(System.getProperty("os.arch", ""))) match = false;
            }
            if (rule.has("features")) match = false;
            if (match) allowed = "allow".equals(rule.get("action").getAsString());
        }
        return allowed;
    }

    private String buildClasspath(JsonObject versionJson, Path versionDir, String versionId, String osType) {
        Path librariesDir = resolveResourceDir("libraries");
        List<String> entries = new ArrayList<>();
        JsonArray libs = versionJson.getAsJsonArray("libraries");
        if (libs != null) {
            for (JsonElement el : libs) {
                JsonObject lib = el.getAsJsonObject();
                if (!rulesMatch(lib.getAsJsonArray("rules"), osType)) continue;
                JsonObject downloads = lib.getAsJsonObject("downloads");
                if (downloads != null) {
                    if (downloads.has("artifact")) {
                        String path = downloads.getAsJsonObject("artifact").get("path").getAsString();
                        entries.add(librariesDir.resolve(path).toAbsolutePath().toString());
                    }
                } else if (lib.has("name")) {
                    String mavenPath = mavenPath(lib.get("name").getAsString());
                    if (mavenPath != null) {
                        entries.add(librariesDir.resolve(mavenPath).toAbsolutePath().toString());
                    }
                }
            }
        }
        entries.add(versionDir.resolve(versionId + ".jar").toAbsolutePath().toString());
        return String.join(System.getProperty("path.separator"), entries);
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

    private String replacePlaceholders(String s, Map<String, String> ph) {
        for (Map.Entry<String, String> e : ph.entrySet()) s = s.replace(e.getKey(), e.getValue());
        return s;
    }

    private String currentOsType() {
        String os = System.getProperty("os.name").toLowerCase();
        return os.contains("win") ? "windows" : os.contains("mac") ? "osx" : "linux";
    }

    private String javaPathFor(JsonObject versionJson) {
        if (!customJavaPath.isEmpty()) {
            Path p = Path.of(customJavaPath);
            if (Files.isExecutable(p) && !Files.isDirectory(p)) return p.toString();
            String exe = isWindows() ? "java.exe" : "java";
            Path p2 = p.resolve("bin").resolve(exe);
            if (Files.isExecutable(p2)) return p2.toString();
            throw new IllegalStateException("自定义 Java 路径无效: " + customJavaPath);
        }

        int required = requiredJavaMajor(versionJson);
        String exe = isWindows() ? "java.exe" : "java";

        String component = versionJson.has("javaVersion")
                && versionJson.getAsJsonObject("javaVersion").has("component")
                ? versionJson.getAsJsonObject("javaVersion").get("component").getAsString()
                : null;
        if (component != null) {
            Path p = findMojangRuntime(component);
            if (p != null) return p.toString();
        }

        for (String env : new String[]{"MINECRAFT_JAVA_" + required, "JAVA_HOME_" + required}) {
            String home = System.getenv(env);
            if (home != null) {
                Path p = Path.of(home, "bin", exe);
                if (Files.isExecutable(p)) return p.toString();
            }
        }

        String found = findInstalledJdk(required);
        if (found != null) return found;

        String current = Path.of(System.getProperty("java.home"), "bin", exe).toString();
        if (currentMajorVersion() == required) return current;

        throw new IllegalStateException("需要 Java " + required + " 来运行该版本。请安装 JDK " + required + "。");
    }

    private int requiredJavaMajor(JsonObject versionJson) {
        if (versionJson.has("javaVersion")
                && versionJson.getAsJsonObject("javaVersion").has("majorVersion")) {
            return versionJson.getAsJsonObject("javaVersion").get("majorVersion").getAsInt();
        }
        return 8;
    }

    private Path findMojangRuntime(String component) {
        String exe = isWindows() ? "java.exe" : "java";
        for (Path base : new Path[]{gameDir.resolve("runtime").resolve(component), baseMcDir.resolve("runtime").resolve(component)}) {
            if (!Files.isDirectory(base)) continue;
            try (var stream = Files.list(base)) {
                for (Path osDir : stream.filter(Files::isDirectory).collect(Collectors.toList())) {
                    Path p = osDir.resolve(component).resolve("bin").resolve(exe);
                    if (Files.isExecutable(p)) return p;
                    for (String sub : new String[]{"jre", "java-runtime"}) {
                        Path p2 = osDir.resolve(sub).resolve("bin").resolve(exe);
                        if (Files.isExecutable(p2)) return p2;
                    }
                    Path p3 = osDir.resolve("bin").resolve(exe);
                    if (Files.isExecutable(p3)) return p3;
                }
            } catch (Exception ignored) {}
        }
        return null;
    }

    private String findInstalledJdk(int major) {
        String exe = isWindows() ? "java.exe" : "java";
        String javaHomeEnv = System.getenv("JAVA_HOME");
        if (javaHomeEnv != null) {
            Path jh = Path.of(javaHomeEnv);
            Path java = jh.resolve("bin").resolve(exe);
            if (Files.isExecutable(java) && homeMatchesMajor(jh, major)) return java.toString();
        }

        List<Path> candidates = new ArrayList<>();
        if (isWindows()) {
            for (String env : new String[]{"ProgramFiles", "ProgramFiles(x86)", "ProgramW6432"}) {
                String root = System.getenv(env);
                if (root == null) continue;
                for (String brand : new String[]{
                        "Java", "Eclipse Adoptium", "Microsoft",
                        "Amazon Corretto", "Zulu", "BellSoft", "AdoptOpenJDK"}) {
                    Path p = Path.of(root, brand);
                    if (!Files.isDirectory(p)) continue;
                    try (var s = Files.list(p)) {
                        s.filter(Files::isDirectory).forEach(candidates::add);
                    } catch (Exception ignored) {}
                }
            }
        } else if (isMac()) {
            candidates.addAll(List.of(
                    Path.of("/Library/Java/JavaVirtualMachines"),
                    Path.of(System.getProperty("user.home"), "Library/Java/JavaVirtualMachines")));
        } else {
            candidates.add(Path.of("/usr/lib/jvm"));
            candidates.add(Path.of("/usr/java"));
            String uh = System.getProperty("user.home");
            if (uh != null) candidates.add(Path.of(uh, ".sdkman/candidates/java"));
        }

        for (Path dir : candidates) {
            if (!Files.isDirectory(dir)) continue;
            try (var s = Files.list(dir)) {
                for (Path jdk : s.filter(Files::isDirectory).collect(Collectors.toList())) {
                    Path home = jdk.resolve("Contents/Home");
                    if (!Files.isDirectory(home)) home = jdk;
                    Path java = home.resolve("bin").resolve(exe);
                    if (!Files.isExecutable(java)) continue;
                    if (homeMatchesMajor(home, major)) return java.toString();
                }
            } catch (Exception ignored) {}
        }
        return null;
    }

    private boolean homeMatchesMajor(Path home, int major) {
        try {
            Path release = home.resolve("release");
            if (Files.exists(release)) {
                for (String line : Files.readAllLines(release)) {
                    if (line.startsWith("JAVA_VERSION=")) {
                        String ver = line.substring("JAVA_VERSION=".length()).replace("\"", "").trim();
                        if (parseMajor(ver) == major) return true;
                        break;
                    }
                }
            }
        } catch (Exception ignored) {}
        Path fn = home.getFileName();
        return fn != null && matchesMajor(fn.toString(), major);
    }

    private int parseMajor(String version) {
        if (version == null || version.isEmpty()) return -1;
        try {
            if (version.startsWith("1.")) {
                int idx = version.indexOf('.', 2);
                return Integer.parseInt(version.substring(2, idx < 0 ? version.length() : idx));
            }
            int idx = version.indexOf('.');
            return Integer.parseInt(idx < 0 ? version : version.substring(0, idx));
        } catch (Exception e) {
            return -1;
        }
    }

    private boolean matchesMajor(String name, int major) {
        Matcher m1 = Pattern.compile("(?:^|[^0-9])1\\.(\\d+)").matcher(name);
        if (m1.find()) return Integer.parseInt(m1.group(1)) == major;
        Matcher m2 = Pattern.compile("(?:^|[^0-9])(\\d+)(?:[.\\-_]|$)").matcher(name);
        if (m2.find()) {
            int v = Integer.parseInt(m2.group(1));
            return v >= 2 && v == major;
        }
        return false;
    }

    private boolean isWindows() {
        return System.getProperty("os.name").toLowerCase().contains("win");
    }

    private boolean isMac() {
        return System.getProperty("os.name").toLowerCase().contains("mac");
    }

    private int currentMajorVersion() {
        return parseMajor(System.getProperty("java.version"));
    }
}