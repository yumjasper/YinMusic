package com.olbyine.music.data;

import okhttp3.*;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.CancellationException;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.LongSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import static com.olbyine.music.data.YinReleaseAssetPolicy.*;
import com.olbyine.music.data.YinReleaseAssetPolicy.Source;

/** Public-only dual release transport. No account, cookie, bearer token or music-service configuration. */
public final class YinReleaseChannel {
    private static final long METADATA_LIMIT=1024*1024, CHECKSUM_LIMIT=64*1024;
    private static final long METADATA_MS=8_000, GITHUB_MS=120_000, GITEE_MS=240_000;
    private static final long SLOW_WINDOW_NS=TimeUnit.SECONDS.toNanos(5), MIN_BYTES_PER_SECOND=128*1024;
    private final OkHttpClient meta, gh, gt;
    private final LongSupplier clock;
    private final String agent;
    private static final Pattern HASH_LINE=Pattern.compile("^([0-9a-fA-F]{64})[ \\t]+\\*?([^\\r\\n]+)$");
    private static final Pattern LEGACY_HASH=Pattern.compile("(?m)^SHA-256[：:][ \\t]*([0-9a-fA-F]{64})[ \\t]*\\r?$");
    private static final Pattern LEGACY_SIZE=Pattern.compile("(?m)^文件大小[：:][ \\t]*([0-9][0-9,]*)[ \\t]*字节[ \\t]*\\r?$");

    public static final class Release {
        public final Asset asset;
        public final String notes;
        Release(Asset asset,String notes){this.asset=asset;this.notes=notes;}
    }
    /** Cancellation immediately cancels blocked OkHttp I/O. */
    public static final class Token {
        private boolean cancelled;
        private Call call;
        public synchronized void cancel(){cancelled=true;if(call!=null)call.cancel();}
        synchronized void attach(Call c){check();call=c;}
        synchronized void detach(Call c){if(call==c)call=null;}
        public synchronized void check(){if(cancelled||Thread.currentThread().isInterrupted())throw new CancellationException("Update cancelled");}
    }
    public static final class InvalidRelease extends IOException {
        public InvalidRelease(String message){super(message);}
    }
    public YinReleaseChannel(String version){this(new OkHttpClient(),System::nanoTime,version);}
    /** Injection seam for actual transport regression with synthetic responses and monotonic time. */
    YinReleaseChannel(OkHttpClient base,LongSupplier clock,String version){
        this.clock=clock;this.agent="YinMusic/"+version;
        meta=client(base,3,4,8);gh=client(base,5,6,120);gt=client(base,8,12,240);
    }
    private static OkHttpClient client(OkHttpClient base,int connect,int read,int total){
        return base.newBuilder().followRedirects(false).followSslRedirects(false)
            .retryOnConnectionFailure(false).cookieJar(CookieJar.NO_COOKIES)
            .authenticator(Authenticator.NONE).proxyAuthenticator(Authenticator.NONE)
            .connectTimeout(connect,TimeUnit.SECONDS).readTimeout(read,TimeUnit.SECONDS)
            .callTimeout(total,TimeUnit.SECONDS).build();
    }
    private interface Reader<T>{T read(ResponseBody body,long deadline)throws IOException;}
    /** Entire request including redirects is bounded. Metadata never redirects. */
    private <T>T request(Source source,String initial,boolean redirect,OkHttpClient client,long millis,Token token,Reader<T> reader)throws IOException{
        HttpUrl url=HttpUrl.parse(initial);
        if(url==null)throw new InvalidRelease("发布地址不正确");
        long deadline=clock.getAsLong()+TimeUnit.MILLISECONDS.toNanos(millis);
        for(int redirects=0;;redirects++){
            token.check();
            if(redirect&&(!downloadHost(source,url.scheme(),url.host(),url.port(),url.username(),url.password())
                    ||url.host().equals(source.host)&&!allowedRootRedirect(source,url,initial)))
                throw new InvalidRelease("下载重定向不属于可信发布源");
            if(!redirect&&!url.toString().equals(initial))throw new InvalidRelease("发布API不允许重定向");
            Request.Builder builder=new Request.Builder().url(url).header("User-Agent",agent).header("Accept-Encoding","identity");
            if(!redirect){
                builder.header("Accept",source==Source.GITHUB?"application/vnd.github+json":"application/json");
                if(source==Source.GITHUB)builder.header("X-GitHub-Api-Version","2022-11-28");
            }
            Call call=client.newCall(builder.build());
            long remaining=deadline-clock.getAsLong();
            if(remaining<=0)throw new IOException("发布请求超时");
            call.timeout().timeout(remaining,TimeUnit.NANOSECONDS);
            token.attach(call);
            try(Response response=call.execute()){
                token.check();
                int code=response.code();
                if(code==301||code==302||code==303||code==307||code==308){
                    if(!redirect||redirects>=5)throw new InvalidRelease("发布重定向异常");
                    String location=response.header("Location");
                    url=location==null?null:url.resolve(location);
                    if(url==null)throw new InvalidRelease("下载地址无效");
                }else{
                    if(!response.isSuccessful())throw new IOException(source.display+" HTTP "+code);
                    ResponseBody body=response.body();
                    if(body==null)throw new InvalidRelease("发布响应为空");
                    return reader.read(body,deadline);
                }
            }catch(IOException e){token.check();throw e;}finally{token.detach(call);}
        }
    }
    private static boolean allowedRootRedirect(Source source,HttpUrl url,String initial){
        if(url.toString().equals(initial))return true;
        // Real Gitee release downloads first redirect through the same project's attachment ID.
        // Do not permit other repositories, arbitrary Gitee pages, or altered file names.
        if(source!=Source.GITEE||url.encodedQuery()!=null||url.fragment()!=null)return false;
        HttpUrl original=HttpUrl.parse(initial);
        if(original==null)return false;
        List<String> parts=url.pathSegments(), origin=original.pathSegments();
        return parts.size()==6 && parts.get(0).equals("yesterjunior") && parts.get(1).equals("yinmusic")
            && parts.get(2).equals("attach_files") && parts.get(3).matches("[0-9]+")
            && parts.get(4).equals("download") && parts.get(5).equals(origin.get(origin.size()-1));
    }
    private void checkDeadline(long deadline,Token token)throws IOException{
        token.check();if(clock.getAsLong()>deadline)throw new IOException("发布请求超时");
    }
    private String text(Source source,String url,boolean redirect,long limit,Token token)throws IOException{
        return request(source,url,redirect,meta,METADATA_MS,token,(body,deadline)->{
            if(body.contentLength()>limit)throw new InvalidRelease("发布信息超过允许大小");
            try(InputStream in=body.byteStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] b=new byte[8192];long total=0;
                for(int n;(n=in.read(b))!=-1;){
                    checkDeadline(deadline,token);total+=n;
                    if(total>limit)throw new InvalidRelease("发布信息超过允许大小");
                    out.write(b,0,n);
                }
                checkDeadline(deadline,token);return new String(out.toByteArray(),StandardCharsets.UTF_8);
            }
        });
    }
    private JSONObject metadata(Source source,String url,Token token)throws IOException{
        String body=text(source,url,false,METADATA_LIMIT,token);
        try{
            JSONObject json=new JSONObject(body);
            if(!stableTag(json.optString("tag_name",""))||json.optBoolean("prerelease",true)||
                (source==Source.GITHUB?json.optBoolean("draft",true):json.has("draft")&&json.optBoolean("draft",true)))
                throw new InvalidRelease("发布渠道未提供稳定版本");
            return json;
        }catch(InvalidRelease e){throw e;}catch(Exception e){throw new InvalidRelease("发布信息格式不正确");}
    }
    private static JSONArray items(JSONObject json)throws InvalidRelease{
        JSONArray array=json.optJSONArray("assets");
        if(array==null)throw new InvalidRelease("发布包缺少附件信息");return array;
    }
    private static List<JSONObject> formalCandidates(Source source,JSONObject json)throws InvalidRelease{
        List<JSONObject> result=new ArrayList<>();JSONArray array=items(json);String tag=json.optString("tag_name");
        for(int i=0;i<array.length();i++){
            JSONObject item=array.optJSONObject(i);if(item==null)continue;
            if(source==Source.GITHUB&&!"uploaded".equals(item.optString("state")))continue;
            if(source==Source.GITEE&&item.has("state")&&!item.isNull("state")&&!"uploaded".equals(item.optString("state")))continue;
            // Placeholder digest validates syntax only, never accepted for downloaded bytes.
            if(parse(source,tag,item.optString("name"),item.optString("browser_download_url"),
                "sha256:0000000000000000000000000000000000000000000000000000000000000000",source==Source.GITHUB?1:-1)!=null)result.add(item);
        }
        Set<String> seen=new HashSet<>();
        for(JSONObject item:result)if(!seen.add(item.optString("name")))throw new InvalidRelease("发布包含重复安装包");
        if(result.isEmpty())throw new InvalidRelease("最新发布没有可识别的正式安装包");return result;
    }
    private static Map<String,String> strictChecksums(String text)throws InvalidRelease{
        Map<String,String>sums=new HashMap<>();
        for(String line:text.split("\\r?\\n")){
            if(line.trim().isEmpty())continue;Matcher m=HASH_LINE.matcher(line);
            if(!m.matches()||sums.put(m.group(2),"sha256:"+m.group(1).toLowerCase(Locale.ROOT))!=null)
                throw new InvalidRelease("SHA256SUMS 格式或重复项不正确");
        }
        if(sums.isEmpty())throw new InvalidRelease("SHA256SUMS 为空");return sums;
    }
    private Map<String,String> giteeSums(JSONObject json,List<JSONObject> candidates,Token token,Asset pinned)throws IOException{
        String tag=json.optString("tag_name");JSONArray list=items(json);JSONObject checksum=null;
        for(int i=0;i<list.length();i++){
            JSONObject a=list.optJSONObject(i);
            if(a!=null&&"SHA256SUMS".equals(a.optString("name"))){
                if(checksum!=null||!Source.GITEE.download(tag,"SHA256SUMS").equals(a.optString("browser_download_url")))
                    throw new InvalidRelease("Gitee 校验和附件地址异常");
                checksum=a;
            }
        }
        if(checksum!=null)return strictChecksums(text(Source.GITEE,Source.GITEE.download(tag,"SHA256SUMS"),true,CHECKSUM_LIMIT,token));
        // Compatibility for existing single-APK Gitee releases with a complete sole digest line.
        String notes=json.optString("body","");Matcher m=LEGACY_HASH.matcher(notes);int labels=0;
        for(String line:notes.split("\\r?\\n"))if(line.trim().matches("(?i)^SHA[- ]?256[ \\t]*[:：].*"))labels++;
        if(candidates.size()==1&&labels==1&&m.find()){
            String value="sha256:"+m.group(1).toLowerCase(Locale.ROOT);
            if(!m.find())return Collections.singletonMap(candidates.get(0).optString("name"),value);
        }
        if(labels!=0)throw new InvalidRelease("Gitee 发布正文摘要不明确");
        if(pinned!=null)return Collections.singletonMap(pinned.name,"sha256:"+pinned.sha256);
        throw new InvalidRelease("Gitee 发布缺少可验证的 SHA256SUMS");
    }
    private static long size(JSONObject item,JSONObject release,boolean legacyOnly)throws InvalidRelease{
        if(item.has("size")&&!item.isNull("size")){
            long n=item.optLong("size",-2);
            if(n<=0||n>MAX_APK_BYTES)throw new InvalidRelease("发布安装包大小异常");return n;
        }
        if(legacyOnly){
            Matcher m=LEGACY_SIZE.matcher(release.optString("body",""));
            if(m.find())try{
                long n=Long.parseLong(m.group(1).replace(",",""));
                if(m.find()||n<=0||n>MAX_APK_BYTES)throw new NumberFormatException();return n;
            }catch(NumberFormatException e){throw new InvalidRelease("Gitee 发布大小异常");}
        }
        return -1;
    }
    private Release parseRelease(Source source,JSONObject json,List<String> abis,Token token,Asset pinned)throws IOException{
        List<JSONObject> candidates=formalCandidates(source,json);
        Map<String,String> hashes=source==Source.GITEE?giteeSums(json,candidates,token,pinned):Collections.emptyMap();
        List<Asset> assets=new ArrayList<>();String tag=json.optString("tag_name");
        for(JSONObject item:candidates){
            String name=item.optString("name");String digest=source==Source.GITHUB?item.optString("digest"):hashes.get(name);
            if(digest==null||digest.isEmpty())throw new InvalidRelease("正式安装包缺少 SHA-256 校验值");
            Asset a=parse(source,tag,name,item.optString("browser_download_url"),digest,size(item,json,source==Source.GITEE&&candidates.size()==1));
            if(a==null)throw new InvalidRelease("正式安装包元数据校验失败");assets.add(a);
        }
        Asset a=choose(assets,abis);
        if(a==null)throw new InvalidRelease("最新发布没有适配本机的正式安装包");
        return new Release(a,plainNotes(json.optString("body","")));
    }
    public Release check(List<String> abis,long installedCode,Token token,Consumer<String> status)throws IOException{
        try{
            status.accept("正在检查 GitHub 更新");
            Release release=parseRelease(Source.GITHUB,metadata(Source.GITHUB,Source.GITHUB.latest(),token),abis,token,null);
            return newer(release.asset,installedCode)?release:null;
        }catch(IOException ghError){
            token.check();status.accept("GitHub 无法及时响应，正在检查 Gitee 镜像");
            try{
                Release release=parseRelease(Source.GITEE,metadata(Source.GITEE,Source.GITEE.latest(),token),abis,token,null);
                if(!newer(release.asset,installedCode)){
                    status.accept("Gitee 镜像无较新版本；GitHub 暂不可达，无法确认其最新状态");return null;
                }
                return release;
            }catch(IOException gtError){
                token.check();throw new IOException("GitHub 检查失败，Gitee 镜像不可用或无法验证："+safeReason(gtError));
            }
        }
    }
    private static String safeReason(IOException e){return e instanceof InvalidRelease?e.getMessage():"连接超时、断网或服务异常";}
    private Asset mirror(Asset pinned,Token token)throws IOException{
        String tag="v"+pinned.version;JSONObject json;
        try{json=metadata(Source.GITEE,Source.GITEE.tagged(tag),token);}
        catch(IOException e){token.check();throw new IOException("Gitee 镜像未同步目标版本 "+tag+" 或暂不可达");}
        if(!tag.equals(json.optString("tag_name")))throw new InvalidRelease("Gitee 镜像版本与已选更新不同");
        Release release=parseRelease(Source.GITEE,json,Collections.singletonList(pinned.abi),token,pinned);
        if(!sameRelease(pinned,release.asset))throw new InvalidRelease("Gitee 镜像与已选版本的摘要或大小不同");
        Asset exact=parse(Source.GITEE,tag,pinned.name,Source.GITEE.download(tag,pinned.name),"sha256:"+pinned.sha256,pinned.size);
        if(exact==null)throw new InvalidRelease("Gitee 镜像身份无效");return exact;
    }
    /** Caller gives a private temporary path. A failure never leaves a complete cache artifact. */
    public Source download(Asset asset,File temporary,Token token,IntConsumer progress,Consumer<String> status)throws IOException{
        boolean success=false;
        try{
            status.accept(asset.source.display+" 下载中");
            try{transfer(asset,temporary,token,progress);success=true;return asset.source;}
            catch(InvalidRelease invalid){throw invalid;}
            catch(IOException network){
                token.check();
                if(asset.source!=Source.GITHUB)throw new IOException("Gitee 下载失败，请检查网络后重试");
                if(temporary.exists()&&!temporary.delete())throw new InvalidRelease("无法清理未完成下载");
                status.accept("GitHub 下载超时、过慢或不可达，正在切换 Gitee 同版本镜像");progress.accept(0);
                try {
                    Asset alternative=mirror(asset,token);
                    status.accept("Gitee 同版本镜像下载中");
                    transfer(alternative,temporary,token,progress);success=true;return Source.GITEE;
                } catch (InvalidRelease invalid) { throw invalid; }
                  catch (IOException mirrorFailure) {
                    token.check();
                    // The selected tag's unavailability is reported by mirror(); never expose a CDN signed URL.
                    String message=mirrorFailure.getMessage();
                    if(message!=null&&message.startsWith("Gitee 镜像未同步目标版本"))throw mirrorFailure;
                    throw new IOException("GitHub 下载失败，Gitee 同版本镜像也暂不可达，请稍后重试");
                }
            }
        }finally{if(!success&&temporary.exists())temporary.delete();}
    }
    private void transfer(Asset asset,File temporary,Token token,IntConsumer progress)throws IOException{
        Source source=asset.source;
        request(source,asset.url,true,source==Source.GITHUB?gh:gt,source==Source.GITHUB?GITHUB_MS:GITEE_MS,token,(body,deadline)->{
            long declared=body.contentLength();
            if(declared==0||declared>MAX_APK_BYTES||(declared>0&&asset.size>0&&declared!=asset.size))
                throw new InvalidRelease("安装包文件大小校验失败");
            long expected=asset.size>0?asset.size:declared;MessageDigest digest;
            try{digest=MessageDigest.getInstance("SHA-256");}catch(Exception e){throw new IOException("无法校验摘要");}
            long count=0,windowStart=clock.getAsLong(),windowBytes=0;int last=-2,slowWindows=0;
            try(InputStream input=body.byteStream();OutputStream output=new BufferedOutputStream(new FileOutputStream(temporary))){
                byte[] b=new byte[64*1024];
                for(int n;(n=input.read(b))!=-1;){
                    checkDeadline(deadline,token);count+=n;windowBytes+=n;
                    if(count>MAX_APK_BYTES||(asset.size>0&&count>asset.size)||(declared>0&&count>declared))
                        throw new InvalidRelease("安装包超过允许或声明大小");
                    digest.update(b,0,n);output.write(b,0,n);
                    long elapsed=clock.getAsLong()-windowStart;
                    if(source==Source.GITHUB&&elapsed>=SLOW_WINDOW_NS){
                        if(windowBytes*1_000_000_000.0/elapsed<MIN_BYTES_PER_SECOND)slowWindows++;else slowWindows=0;
                        if(slowWindows>=2)throw new IOException("GitHub 下载持续过慢");
                        windowStart=clock.getAsLong();windowBytes=0;
                    }
                    int p=expected>0?(int)Math.min(99,count*100/expected):-1;
                    if(p!=last){progress.accept(p);last=p;}
                }
                checkDeadline(deadline,token);
            }
            if((declared>0&&count!=declared)||!bytesMatch(asset,count,hex(digest.digest())))
                throw new InvalidRelease("安装包 SHA-256 或文件大小校验失败");
            return null;
        });
    }
    private static String hex(byte[] bytes){StringBuilder s=new StringBuilder(bytes.length*2);for(byte b:bytes)s.append(String.format(Locale.ROOT,"%02x",b&255));return s.toString();}
    /** Compose's Text remains plain text; strip common structural Markdown syntax. */
    public static String plainNotes(String notes){
        if(notes==null)return "";
        String clean=notes.replace("\r\n","\n").replaceAll("(?m)^[ \\t]{0,3}#{1,6}[ \\t]+","")
            .replaceAll("(?m)^[ \\t]*[-*_]{3,}[ \\t]*$","").replaceAll("(?m)^[ \\t]*\\x60{3}[^\\n]*$","")
            .replaceAll("(?m)^[ \\t]*[-*][ \\t]+","\u2022 ")
            .replaceAll("\\[([^\\]\\n]+)]\\(https?://[^)\\n]+\\)","$1")
            .replace("**","").replace("__","").replace(String.valueOf((char)96),"").trim();
        return clean.substring(0,Math.min(6000,clean.length()));
    }
}
