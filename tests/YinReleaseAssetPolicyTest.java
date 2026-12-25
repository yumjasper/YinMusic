import com.olbyine.music.data.YinReleaseAssetPolicy;
import com.olbyine.music.data.YinReleaseAssetPolicy.Asset;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Set;
import java.util.HexFormat;

public class YinReleaseAssetPolicyTest {
    static int count;
    static void check(boolean b, String description) {
        if (!b) throw new AssertionError(description);
        count++;
        System.out.println("PASS " + description);
    }
    static final String TAG = "v2.5.12";
    static final String NAME = "YinMusic-2.5.12-code41-formal-arm64-v8a.apk";
    static final String BASE = "https://github.com/yumjasper/YinMusic/releases/download/" + TAG + "/";
    static String hash(byte[] b) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));
    }
    static Asset asset(String name, String digest, long size) {
        return YinReleaseAssetPolicy.parse(TAG,name,BASE+name,"sha256:"+digest,size);
    }
    public static void main(String[] args) throws Exception {
        byte[] payload = "synthetic package bytes for digest policy only".getBytes(StandardCharsets.UTF_8);
        String sha = hash(payload);
        Asset good = asset(NAME, sha, payload.length);
        check(good != null && good.code == 41 && good.version.equals("2.5.12"), "formal TAG and asset versionCode");
        check(YinReleaseAssetPolicy.parse("v2.5.12-rc1",NAME,BASE+NAME,"sha256:"+sha,payload.length)==null,"reject prerelease tag");
        check(YinReleaseAssetPolicy.parse("v2.5.13",NAME,BASE+NAME,"sha256:"+sha,payload.length)==null,"reject mismatched tag/name");
        check(YinReleaseAssetPolicy.parse(TAG,NAME,"https://outside.test/"+NAME,"sha256:"+sha,payload.length)==null,"reject foreign URL");
        check(YinReleaseAssetPolicy.parse(TAG,NAME,BASE+NAME+"?extra=1","sha256:"+sha,payload.length)==null,"reject altered release URL");
        check(asset(NAME,"bad",payload.length)==null,"reject malformed digest");
        check(asset(NAME,sha,0)==null,"reject empty file metadata");
        check(asset(NAME,sha,YinReleaseAssetPolicy.MAX_APK_BYTES+1)==null,"reject oversized file metadata");
        check(asset(NAME.replace("formal","qa"),sha,payload.length)==null,"reject QA asset");
        check(asset(NAME.replace("code41","code2147483648"),sha,payload.length)==null,"reject overflow versionCode");
        check(YinReleaseAssetPolicy.newer(good,40),"newer versionCode");
        check(!YinReleaseAssetPolicy.newer(good,41) && !YinReleaseAssetPolicy.newer(good,42),"reject same version/downgrade");
        check(YinReleaseAssetPolicy.choose(List.of(good),List.of("x86_64"))==null,"reject unsupported ABI");
        check(YinReleaseAssetPolicy.choose(List.of(good,good),List.of("arm64-v8a"))==null,"reject ambiguous duplicates");
        Asset x86 = asset(NAME.replace("arm64-v8a","x86_64"),sha,payload.length);
        check(YinReleaseAssetPolicy.choose(List.of(good,x86),List.of("x86_64","arm64-v8a"))==x86,"ABI preference");
        Asset inconsistent = asset(NAME.replace("code41","code42").replace("arm64-v8a","x86_64"),sha,payload.length);
        check(YinReleaseAssetPolicy.choose(List.of(good,inconsistent),List.of("arm64-v8a"))==null,"reject inconsistent versionCodes");
        check(YinReleaseAssetPolicy.bytesMatch(good,payload.length,hash(payload)),"real SHA and bytes match");
        payload[0] ^= 1;
        check(!YinReleaseAssetPolicy.bytesMatch(good,payload.length,hash(payload)),"reject tampered bytes");
        check(!YinReleaseAssetPolicy.bytesMatch(good,payload.length-1,sha),"reject truncated payload");
        check(YinReleaseAssetPolicy.downloadHost("https","release-assets.githubusercontent.com",443,"",""),"official CDN");
        check(!YinReleaseAssetPolicy.downloadHost("http","github.com",80,"",""),"reject insecure redirect");
        check(!YinReleaseAssetPolicy.downloadHost("https","github.com.evil.test",443,"",""),"reject hostname confusion");
        check(!YinReleaseAssetPolicy.downloadHost("https","github.com",443,"spoof",""),"reject userinfo redirect");
        List<String> installed = List.of("signerA");
        String pkg = "com.ttmusic.app.yin";
        check(YinReleaseAssetPolicy.archiveIdentity(good,pkg,41,"2.5.12",40,installed,installed,Set.of("arm64-v8a")),"exact signer/package/version/ABI");
        check(!YinReleaseAssetPolicy.archiveIdentity(good,pkg,41,"2.5.12",40,installed,List.of("signerB"),Set.of("arm64-v8a")),"reject foreign signer");
        check(!YinReleaseAssetPolicy.archiveIdentity(good,pkg+".productqa",41,"2.5.12",40,installed,installed,Set.of("arm64-v8a")),"reject different package");
        check(!YinReleaseAssetPolicy.archiveIdentity(good,pkg,42,"2.5.12",40,installed,installed,Set.of("arm64-v8a")),"reject false versionCode metadata");
        check(!YinReleaseAssetPolicy.archiveIdentity(good,pkg,41,"2.5.13",40,installed,installed,Set.of("arm64-v8a")),"reject false versionName metadata");
        check(!YinReleaseAssetPolicy.archiveIdentity(good,pkg,41,"2.5.12",40,installed,installed,Set.of("arm64-v8a","x86_64")),"reject false ABI metadata");
        check(!YinReleaseAssetPolicy.archiveIdentity(good,pkg,41,"2.5.12",41,installed,installed,Set.of("arm64-v8a")),"reject installed version changed while downloading");
        check(!YinReleaseAssetPolicy.sameSigners(List.of(),List.of()),"reject missing signer data");
        check(YinReleaseAssetPolicy.sameSigners(List.of("signerA","signerB"),List.of("signerB","signerA")),"compare complete multi-signer sets");
        System.out.println("TOTAL "+count+" passed");
    }
}
