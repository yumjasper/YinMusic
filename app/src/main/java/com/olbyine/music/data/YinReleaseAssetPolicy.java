package com.olbyine.music.data;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Pure release metadata policy shared by updater and offline tests. */
public final class YinReleaseAssetPolicy {
    public static final String APPLICATION_ID = "com.ttmusic.app.yin";
    public static final String REPO = "yumjasper/YinMusic";
    public static final long MAX_APK_BYTES = 512L * 1024L * 1024L;
    private static final Pattern TAG = Pattern.compile("v(0|[1-9][0-9]{0,8})\\.(0|[1-9][0-9]{0,8})\\.(0|[1-9][0-9]{0,8})");
    private static final Pattern ASSET = Pattern.compile("YinMusic-([0-9]+\\.[0-9]+\\.[0-9]+)-code([1-9][0-9]{0,9})-formal-(arm64-v8a|armeabi-v7a|x86_64|x86)\\.apk");
    private static final Pattern DIGEST = Pattern.compile("sha256:([a-fA-F0-9]{64})");
    private static final Set<String> DOWNLOAD_HOSTS = new HashSet<>(java.util.Arrays.asList("github.com", "release-assets.githubusercontent.com", "objects.githubusercontent.com", "github-releases.githubusercontent.com"));
    private YinReleaseAssetPolicy() {}

    public static boolean stableTag(String tag) {
        return tag != null && TAG.matcher(tag).matches();
    }

    public static final class Asset {
        public final String version, abi, name, url, sha256;
        public final long code, size;
        private Asset(String version, long code, String abi, String name, String url, String sha256, long size) {
            this.version = version; this.code = code; this.abi = abi; this.name = name;
            this.url = url; this.sha256 = sha256; this.size = size;
        }
    }

    /** Strict official asset naming/URL policy, including stable version tag and mandatory GitHub SHA-256. */
    public static Asset parse(String tag, String name, String url, String digest, long size) {
        if (!stableTag(tag) || name == null || url == null || digest == null ||
                size <= 0 || size > MAX_APK_BYTES) return null;
        Matcher a = ASSET.matcher(name);
        Matcher d = DIGEST.matcher(digest);
        if (!a.matches() || !d.matches() || !tag.equals("v" + a.group(1))) return null;
        long code;
        try { code = Long.parseLong(a.group(2)); } catch (NumberFormatException e) { return null; }
        if (code > Integer.MAX_VALUE) return null;
        String expected = "https://github.com/" + REPO + "/releases/download/" + tag + "/" + name;
        if (!expected.equals(url)) return null;
        return new Asset(a.group(1), code, a.group(3), name, expected,
                d.group(1).toLowerCase(Locale.ROOT), size);
    }

    /** Native device ABI priority, reject ambiguous duplicate matches. */
    public static Asset choose(List<Asset> assets, List<String> supportedAbis) {
        Long releaseCode = null;
        for (Asset asset : assets) {
            if (asset == null) continue;
            if (releaseCode == null) releaseCode = asset.code;
            else if (releaseCode.longValue() != asset.code) return null;
        }
        for (String abi : supportedAbis) {
            Asset result = null;
            for (Asset asset : assets) {
                if (asset == null || !abi.equals(asset.abi)) continue;
                if (result != null) return null;
                result = asset;
            }
            if (result != null) return result;
        }
        return null;
    }

    public static boolean newer(Asset asset, long installedCode) {
        return asset != null && asset.code > installedCode;
    }

    public static boolean downloadHost(String scheme, String host, int port, String username, String password) {
        return "https".equals(scheme) && port == 443 && DOWNLOAD_HOSTS.contains(host)
                && username.isEmpty() && password.isEmpty();
    }

    public static boolean bytesMatch(Asset asset, long byteCount, String sha256) {
        return asset != null && byteCount == asset.size && asset.sha256.equals(sha256);
    }

    /** Compare complete current signers, not merely a certificate from an untrusted archive's history. */
    public static boolean sameSigners(List<String> installed, List<String> archive) {
        if (installed == null || archive == null || installed.isEmpty() || archive.isEmpty()) return false;
        Set<String> a = new HashSet<>(installed);
        Set<String> b = new HashSet<>(archive);
        return a.size() == installed.size() && b.size() == archive.size() && a.equals(b);
    }

    public static boolean archiveIdentity(Asset asset, String packageName, long code, String versionName,
                                          long currentCode, List<String> installedCerts,
                                          List<String> archiveCerts, Set<String> archiveAbis) {
        return newer(asset, currentCode) && APPLICATION_ID.equals(packageName)
                && asset.code == code && asset.version.equals(versionName)
                && sameSigners(installedCerts, archiveCerts)
                && archiveAbis != null && archiveAbis.size() == 1 && archiveAbis.contains(asset.abi);
    }
}

