package com.olbyine.music.data;

import okhttp3.*;
import okio.*;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicLong;
import static com.olbyine.music.data.YinReleaseAssetPolicy.*;
import com.olbyine.music.data.YinReleaseAssetPolicy.Source;

/** Exercises the same production channel used by UpdateChecker, with a fake network and synthetic package bytes. */
public final class YinReleaseChannelTest {
    static final String TAG="v2.5.16", OLD="v2.5.15";
    static final String NAME="YinMusic-2.5.16-code45-formal-arm64-v8a.apk";
    static final byte[] PAYLOAD=new byte[8192];
    static final List<String> ABI=List.of("arm64-v8a");
    static int passed;
    static String sha;
    static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);passed++;System.out.println("PASS "+label);}
    static String hash(byte[] b)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}
    static final class Fake implements Interceptor {
        final List<String> hits=new ArrayList<>();
        final Map<String,Handler> routes=new HashMap<>();
        final AtomicLong clock=new AtomicLong();
        interface Handler{Response handle(Chain c)throws IOException;}
        @Override public Response intercept(Chain chain)throws IOException{
            Request q=chain.request();String url=q.url().toString();hits.add(url);
            if(q.header("Authorization")!=null||q.header("Cookie")!=null)throw new AssertionError("private credentials");
            Handler h=routes.get(url);if(h==null)throw new IOException("unavailable route");
            return h.handle(chain);
        }
        YinReleaseChannel channel(){return new YinReleaseChannel(new OkHttpClient.Builder().addInterceptor(this).build(),clock::get,"test");}
        void json(String path,JSONObject body){routes.put(path,c->response(c,200,ResponseBody.create(body.toString(),MediaType.parse("application/json"))));}
        void bytes(String path,byte[] bytes){routes.put(path,c->response(c,200,ResponseBody.create(bytes,null)));}
        void status(String path,int status){routes.put(path,c->response(c,status,ResponseBody.create(new byte[0],null)));}
    }
    static Response response(Interceptor.Chain c,int status,ResponseBody body){return new Response.Builder().request(c.request()).protocol(Protocol.HTTP_1_1).code(status).message("fixture").body(body).build();}
    static JSONObject release(Source s,String tag,String name,String digest,Long size,String notes,boolean checksums){
        JSONObject a=new JSONObject().put("name",name).put("browser_download_url",s.download(tag,name));
        if(s==Source.GITHUB){a.put("state","uploaded").put("digest","sha256:"+digest).put("size",size);}
        else if(size!=null)a.put("size",size);
        JSONArray assets=new JSONArray().put(a);
        if(checksums)assets.put(new JSONObject().put("name","SHA256SUMS").put("browser_download_url",s.download(tag,"SHA256SUMS")));
        JSONObject json=new JSONObject().put("tag_name",tag).put("prerelease",false).put("body",notes).put("assets",assets);
        if(s==Source.GITHUB)json.put("draft",false);
        return json;
    }
    static JSONObject gh(){return release(Source.GITHUB,TAG,NAME,sha,(long)PAYLOAD.length,"# Title\n- **Change**",false);}
    static JSONObject gt(boolean sums,String notes){return release(Source.GITEE,TAG,NAME,sha,null,notes,sums);}
    static String legacy(){return "SHA-256："+sha+"\n文件大小：8,192 字节";}
    static YinReleaseChannel.Release check(Fake f,long installed,List<String> status)throws Exception{
        return f.channel().check(ABI,installed,new YinReleaseChannel.Token(),status::add);
    }
    static Asset pinned(){return parse(TAG,NAME,Source.GITHUB.download(TAG,NAME),"sha256:"+sha,PAYLOAD.length);}
    static void sum(Fake f,String tag,String name,String digest){f.bytes(Source.GITEE.download(tag,"SHA256SUMS"),(digest+"  "+name+"\n").getBytes(StandardCharsets.UTF_8));}
    static File temp()throws Exception{return Files.createTempFile("yin-release-fixture-",".apk").toFile();}
    static Source download(Fake f,Asset a,File target,YinReleaseChannel.Token tok,List<String> status,List<Integer> progress)throws Exception{
        return f.channel().download(a,target,tok,progress::add,status::add);
    }
    static void fail(RunnableEx action,String label)throws Exception{
        try{action.run();throw new AssertionError(label+" unexpectedly passed");}
        catch(IOException | CancellationException expected){check(true,label);}
    }
    interface RunnableEx{void run()throws Exception;}
    static ResponseBody streaming(byte[] bytes,long declared,Fake f,YinReleaseChannel.Token cancel,boolean slow){
        return new ResponseBody(){
            int at=0;
            final BufferedSource stream=Okio.buffer(new okio.Source(){
                @Override public long read(Buffer sink,long byteCount)throws IOException{
                    if(at>=bytes.length)return -1;
                    int n=(int)Math.min(Math.min(byteCount,1024),bytes.length-at);
                    sink.write(bytes,at,n);at+=n;
                    if(slow)f.clock.addAndGet(5_100_000_000L);
                    if(cancel!=null)cancel.cancel();
                    return n;
                }
                @Override public Timeout timeout(){return Timeout.NONE;}
                @Override public void close(){}
            });
            @Override public MediaType contentType(){return null;}
            @Override public long contentLength(){return declared;}
            @Override public BufferedSource source(){return stream;}
        };
    }
    public static void main(String[] args)throws Exception{
        for(int i=0;i<PAYLOAD.length;i++)PAYLOAD[i]=(byte)(i*17);
        sha=hash(PAYLOAD);
        if(args.length>0&&args[0].equals("--live")){live();return;}
        if(args.length>0&&args[0].equals("--live-pinned")){livePinned(false);return;}
        if(args.length>0&&args[0].equals("--live-pinned-fixture")){livePinned(true);return;}
        Fake f=new Fake();f.json(Source.GITHUB.latest(),gh());List<String> msg=new ArrayList<>();
        var r=check(f,44,msg);
        check(r.asset.source==Source.GITHUB&&f.hits.equals(List.of(Source.GITHUB.latest())),"healthy GitHub preferred, no Gitee request");
        check(r.notes.equals("Title\n\u2022 Change"),"release notes are plain text");
        check(check(f,45,new ArrayList<>())==null,"GitHub current version no downgrade");
        f=new Fake();f.json(Source.GITEE.latest(),gt(true,"mirror"));sum(f,TAG,NAME,sha);
        r=check(f,44,new ArrayList<>());
        check(r.asset.source==Source.GITEE&&r.asset.size==-1&&r.asset.sha256.equals(sha),"unreachable GitHub -> Gitee checksum, no size accepted");
        f=new Fake();f.json(Source.GITEE.latest(),gt(false,legacy()));
        r=check(f,44,new ArrayList<>());
        check(r.asset.size==PAYLOAD.length&&r.asset.sha256.equals(sha),"legacy unique Gitee body digest and size");
        f=new Fake();f.json(Source.GITEE.latest(),gt(false,"no hash"));Fake f0=f;
        fail(()->check(f0,44,new ArrayList<>()),"missing Gitee checksum rejected");
        f=new Fake();f.json(Source.GITEE.latest(),gt(false,legacy()+"\nSHA-256："+sha));Fake f1=f;
        fail(()->check(f1,44,new ArrayList<>()),"ambiguous Gitee body digest rejected");
        f=new Fake();JSONObject two=gt(false,legacy());two.getJSONArray("assets").put(new JSONObject()
            .put("name",NAME.replace("arm64-v8a","x86_64")).put("browser_download_url",Source.GITEE.download(TAG,NAME.replace("arm64-v8a","x86_64"))));f.json(Source.GITEE.latest(),two);Fake f2=f;
        fail(()->check(f2,44,new ArrayList<>()),"body digest cannot bind two APKs");
        f=new Fake();f.json(Source.GITEE.latest(),gt(true,legacy()));f.bytes(Source.GITEE.download(TAG,"SHA256SUMS"),"wrong".getBytes());Fake f3=f;
        fail(()->check(f3,44,new ArrayList<>()),"malformed SHA256SUMS not bypassed by body");
        f=new Fake();f.json(Source.GITEE.latest(),gt(false,legacy()));msg=new ArrayList<>();
        check(check(f,45,msg)==null&&msg.get(msg.size()-1).contains("Gitee"),"older/current mirror not advertised as confirmed GitHub latest");
        f=new Fake();f.routes.put(Source.GITHUB.latest(),c-> {throw new java.net.SocketTimeoutException("fixture timeout");});f.json(Source.GITEE.latest(),gt(false,legacy()));
        check(check(f,44,new ArrayList<>()).asset.source==Source.GITEE,"metadata timeout fallback");
        f=new Fake();f.json(Source.GITEE.latest(),gt(false,legacy()));Fake f4=f;
        f.routes.put(Source.GITHUB.latest(),c->response(c,200,streaming(gh().toString().getBytes(StandardCharsets.UTF_8),-1,f4,null,true)));
        // Two 5.1s reads exceed metadata's total 8s when response has >1024 bytes.
        JSONObject huge=gh().put("body","a".repeat(3000));f.routes.put(Source.GITHUB.latest(),c->response(c,200,streaming(huge.toString().getBytes(StandardCharsets.UTF_8),-1,f4,null,true)));
        check(check(f,44,new ArrayList<>()).asset.source==Source.GITEE,"slow metadata with continuous bytes still hits total deadline");
        f=new Fake();f.bytes(pinned().url,PAYLOAD);File t=temp();check(download(f,pinned(),t,new YinReleaseChannel.Token(),new ArrayList<>(),new ArrayList<>())==Source.GITHUB&&Arrays.equals(Files.readAllBytes(t.toPath()),PAYLOAD),"healthy GitHub actual transfer");t.delete();
        f=new Fake();f.json(Source.GITEE.tagged(TAG),gt(false,legacy()));f.bytes(Source.GITEE.download(TAG,NAME),PAYLOAD);
        t=temp();check(download(f,pinned(),t,new YinReleaseChannel.Token(),new ArrayList<>(),new ArrayList<>())==Source.GITEE&&f.hits.contains(Source.GITEE.tagged(TAG))&&!f.hits.contains(Source.GITEE.latest()),"failed GitHub download exact-tag same bytes fallback");t.delete();
        f=new Fake();Fake slow=f;f.routes.put(pinned().url,c->response(c,200,streaming(PAYLOAD,PAYLOAD.length,slow,null,true)));f.json(Source.GITEE.tagged(TAG),gt(false,legacy()));
        String cdn="https://foruda.gitee.com/fixture.apk";
        String attachment="https://gitee.com/yesterjunior/yinmusic/attach_files/123/download/"+NAME;
        f.routes.put(Source.GITEE.download(TAG,NAME),c->response(c,302,ResponseBody.create(new byte[0],null)).newBuilder().header("Location",attachment).build());
        f.routes.put(attachment,c->response(c,302,ResponseBody.create(new byte[0],null)).newBuilder().header("Location",cdn).build());f.bytes(cdn,PAYLOAD);
        t=temp();List<Integer> progress=new ArrayList<>();
        check(download(f,pinned(),t,new YinReleaseChannel.Token(),new ArrayList<>(),progress)==Source.GITEE&&Arrays.equals(PAYLOAD,Files.readAllBytes(t.toPath()))&&progress.contains(0)&&f.hits.contains(cdn),"slow stream two windows -> fresh exact mirror, official CDN, no mixed partial bytes");t.delete();
        f=new Fake();f.json(Source.GITEE.tagged(TAG),release(Source.GITEE,OLD,NAME.replace("2.5.16-code45","2.5.15-code44"),sha,null,legacy(),false));Fake wrong=f;File tw=temp();
        fail(()->download(wrong,pinned(),tw,new YinReleaseChannel.Token(),new ArrayList<>(),new ArrayList<>()),"different tag never substituted");
        check(!tw.exists(),"different tag partial deleted");
        f=new Fake();f.status(Source.GITEE.tagged(TAG),404);Fake missing=f;File tm=temp();
        fail(()->download(missing,pinned(),tm,new YinReleaseChannel.Token(),new ArrayList<>(),new ArrayList<>()),"not-yet-synced exact tag fails");
        check(!tm.exists(),"unsynced cache cleaned");
        f=new Fake();f.json(Source.GITEE.tagged(TAG),gt(false,"SHA-256："+"a".repeat(64)));Fake mismatch=f;File tg=temp();
        fail(()->download(mismatch,pinned(),tg,new YinReleaseChannel.Token(),new ArrayList<>(),new ArrayList<>()),"mirror digest conflict rejected");
        check(!tg.exists(),"digest conflict cache cleaned");
        f=new Fake();byte[] bad=PAYLOAD.clone();bad[0]^=1;f.bytes(pinned().url,bad);Fake invalid=f;File tb=temp();
        fail(()->download(invalid,pinned(),tb,new YinReleaseChannel.Token(),new ArrayList<>(),new ArrayList<>()),"corrupt bytes fail closed, no fallback");
        check(!tb.exists()&&f.hits.equals(List.of(pinned().url)),"corrupt cache removed and no untrusted retry");
        f=new Fake();f.json(Source.GITEE.tagged(TAG),gt(false,legacy()));f.routes.put(Source.GITEE.download(TAG,NAME),c->response(c,302,ResponseBody.create(new byte[0],null)).newBuilder().header("Location","https://foruda.gitee.com.evil.test/a").build());Fake foreign=f;File tf=temp();
        fail(()->download(foreign,pinned(),tf,new YinReleaseChannel.Token(),new ArrayList<>(),new ArrayList<>()),"foreign CDN rejected");check(!tf.exists(),"foreign redirect cleans cache");
        f=new Fake();f.json(Source.GITEE.tagged(TAG),gt(false,legacy()));
        f.routes.put(Source.GITEE.download(TAG,NAME),c->response(c,302,ResponseBody.create(new byte[0],null)).newBuilder().header("Location","https://gitee.com/other/project/attach_files/123/download/"+NAME).build());
        Fake foreignRepo=f;File tr=temp();
        fail(()->download(foreignRepo,pinned(),tr,new YinReleaseChannel.Token(),new ArrayList<>(),new ArrayList<>()),"Gitee attachment must remain in exact project");
        check(!tr.exists(),"foreign repo leaves no partial");
        f=new Fake();Asset unknown=parse(Source.GITEE,TAG,NAME,Source.GITEE.download(TAG,NAME),"sha256:"+sha,-1);Fake noSize=f;
        f.routes.put(unknown.url,c->response(c,200,streaming(PAYLOAD,-1,noSize,null,false)));t=temp();progress=new ArrayList<>();
        check(download(f,unknown,t,new YinReleaseChannel.Token(),new ArrayList<>(),progress)==Source.GITEE&&progress.contains(-1)&&Arrays.equals(PAYLOAD,Files.readAllBytes(t.toPath())),"unknown Gitee length uses bounded stream and hash");t.delete();
        f=new Fake();Fake cancellation=f;YinReleaseChannel.Token tok=new YinReleaseChannel.Token();
        f.routes.put(pinned().url,c->response(c,200,streaming(PAYLOAD,PAYLOAD.length,cancellation,tok,false)));File tc=temp();
        fail(()->download(cancellation,pinned(),tc,tok,new ArrayList<>(),new ArrayList<>()),"cancelled in-flight data read");
        check(!tc.exists()&&f.hits.size()==1,"cancellation does not switch channel and cleans partial");
        f=new Fake();Fake offline=f;File td=temp();fail(()->check(offline,44,new ArrayList<>()),"both channels offline report failure");
        fail(()->download(offline,pinned(),td,new YinReleaseChannel.Token(),new ArrayList<>(),new ArrayList<>()),"both downloads unavailable");check(!td.exists(),"failed downloads leave no partial");
        check(!archiveIdentity(unknown,APPLICATION_ID,45,"2.5.16",44,List.of("official"),List.of("foreign"),Set.of("arm64-v8a")),"Gitee still requires original signer");
        check(!archiveIdentity(unknown,APPLICATION_ID,44,"2.5.15",44,List.of("official"),List.of("official"),Set.of("arm64-v8a")),"Gitee versionCode mismatch rejected");
        System.out.println("TOTAL "+passed+" passed");
    }
    static void livePinned(boolean knownFieldsFixture)throws Exception{
        // Public GitHub metadata is allowed; simulate only its APK transfer timing out.
        OkHttpClient client=new OkHttpClient.Builder().addInterceptor(c->{
            if(knownFieldsFixture && c.request().url().toString().equals(Source.GITHUB.latest())){
                // Exact published tag/name/size/digest fields already verified for the 2.5.15 signed release.
                // This is a constructed metadata fixture, not a live successful GitHub API response.
                JSONObject known=release(Source.GITHUB,OLD,"YinMusic-2.5.15-code44-formal-arm64-v8a.apk",
                    "16840a5f01c496d0394890f66a9d72c48e230bbb5687e9a9db307bb4de5327eb",10869869L,"published fields fixture",false);
                return response(c,200,ResponseBody.create(known.toString(),MediaType.parse("application/json")));
            }
            if(c.request().url().host().equals("github.com") && c.request().url().encodedPath().contains("/releases/download/"))
                throw new java.net.SocketTimeoutException("isolated primary download timeout simulation");
            if(c.request().header("Authorization")!=null||c.request().header("Cookie")!=null)throw new AssertionError("unexpected credentials");
            return c.proceed(c.request());
        }).build();
        YinReleaseChannel ch=new YinReleaseChannel(client,System::nanoTime,"public-verification");
        var r=ch.check(ABI,43,new YinReleaseChannel.Token(),s->{});
        check(r!=null&&r.asset.source==Source.GITHUB&&r.asset.code==44&&r.asset.sha256.equals("16840a5f01c496d0394890f66a9d72c48e230bbb5687e9a9db307bb4de5327eb"),knownFieldsFixture?"verified GitHub release fields fixture pins 2.5.15":"actual anonymous GitHub metadata pins 2.5.15");
        File file=temp();
        try{check(ch.download(r.asset,file,new YinReleaseChannel.Token(),n->{},s->{})==Source.GITEE&&file.length()==10869869&&hash(Files.readAllBytes(file.toPath())).equals(r.asset.sha256),"actual Gitee exact-tag fallback matches pinned GitHub bytes");}
        finally{file.delete();}
        System.out.println("TOTAL "+passed+" live pinned passed");
    }
    static void live()throws Exception{
        // Force only the primary's transport failure, then use a real anonymous Gitee request with production code.
        OkHttpClient client=new OkHttpClient.Builder().addInterceptor(c->{
            if(c.request().url().host().equals("api.github.com"))throw new IOException("isolated primary outage simulation");
            if(c.request().header("Authorization")!=null||c.request().header("Cookie")!=null)throw new AssertionError("unexpected credentials");
            return c.proceed(c.request());
        }).build();
        YinReleaseChannel ch=new YinReleaseChannel(client,System::nanoTime,"public-verification");
        var r=ch.check(ABI,43,new YinReleaseChannel.Token(),s->{});
        check(r!=null&&r.asset.source==Source.GITEE&&r.asset.code==44&&r.asset.sha256.equals("16840a5f01c496d0394890f66a9d72c48e230bbb5687e9a9db307bb4de5327eb"),"anonymous actual Gitee metadata exact existing release");
        File file=temp();
        try{check(ch.download(r.asset,file,new YinReleaseChannel.Token(),n->{},s->{})==Source.GITEE&&file.length()==10869869&&hash(Files.readAllBytes(file.toPath())).equals(r.asset.sha256),"anonymous actual Gitee CDN APK exact official digest");}
        finally{file.delete();}
        System.out.println("TOTAL "+passed+" live passed");
    }
}
