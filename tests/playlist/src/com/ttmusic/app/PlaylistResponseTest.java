package com.ttmusic.app;
import org.json.*;
import java.util.*;

public final class PlaylistResponseTest {
    private static int count;
    private static void ok(boolean condition,String label) {
        if(!condition) throw new AssertionError(label);
        count++; System.out.println("PASS "+label);
    }
    private interface Checked {void run() throws Exception;}
    private static void rejects(Checked f,String expected,String label) throws Exception {
        try{f.run();throw new AssertionError(label+" expected unavailable");}
        catch(PlaylistResponse.Unavailable e){ok(expected.equals(e.getMessage()),label);}
    }
    private static JSONObject body(String src,int page,int total,JSONArray arr) {
        return new JSONObject().put("source",src).put("page",page).put("total",total).put("list",arr);
    }
    private static JSONObject song(String src){
        return new JSONObject().put("songmid","qa-track").put("name","Synthetic metadata").put("source",src);
    }
    public static void main(String[] args) throws Exception {
        final String detailError=PlaylistResponse.DETAIL_UNAVAILABLE,listError=PlaylistResponse.LIST_UNAVAILABLE;
        JSONObject scalars=new JSONObject().put("null",JSONObject.NULL).put("obj",new JSONObject().put("name","noise"))
            .put("arr",new JSONArray().put("noise")).put("bool",true).put("blank","  ")
            .put("id","digest-8__3003724795").put("num",3003724795L)
            .put("serialized",new JSONObject().put("name","noise").toString()).put("serializedArray","[1,2]")
            .put("bracket","[Live] Synthetic").put("aloneBracket","[Live]").put("title","  Synthetic title  ");
        ok(PlaylistResponse.scalarText(scalars,"null","obj","arr","bool","blank").isEmpty(),"actual invalid scalar types rejected");
        ok(PlaylistResponse.scalarText(scalars,"id").equals("digest-8__3003724795"),"digest prefix preserved byte-for-byte");
        ok(PlaylistResponse.scalarText(scalars,"num").equals("3003724795"),"valid numeric raw ID exact");
        ok(PlaylistResponse.humanText(scalars,"serialized","serializedArray","bool","obj","arr","title").equals("Synthetic title"),"JSON objects/arrays never become visible display labels");
        ok(PlaylistResponse.humanText(scalars,"aloneBracket").equals("[Live]"),"plain bracketed title not misclassified as JSON");
        ok(PlaylistResponse.humanText(scalars,"bracket").equals("[Live] Synthetic"),"human punctuation preserved");
        for(String src:new String[]{"kw","kg","tx","wy","mg"}){
            Object rawId=src.equals("kw")?"digest-8__3003724795":src.equals("tx")?3003724795L:"qa-"+src+"-id";
            JSONObject head=new JSONObject().put("name","Synthetic "+src+" collection").put("img","https://example.invalid/fixture-cover")
              .put("desc","Synthetic description").put("author","QA person").put("play_count",0);
            JSONObject d=body(src,1,1,new JSONArray().put(song(src))).put("info",head).put("name",new JSONObject().put("wrong","value"));
            JSONObject normalized=PlaylistResponse.detail(d,src,1);
            ok(normalized.getString("name").equals("Synthetic "+src+" collection")&&normalized.getString("title").equals(normalized.getString("name"))
                 &&normalized.getString("desc").equals("Synthetic description")&&normalized.getString("description").equals("Synthetic description")
                 &&normalized.getString("author").equals("QA person")&&normalized.getString("img").equals("https://example.invalid/fixture-cover")
                 &&normalized.getString("play_count").equals("0"),src+" nested metadata canonical fields");
            JSONObject row=new JSONObject().put("id",rawId).put("title","Synthetic "+src).put("creator",new JSONObject().put("nickname","QA person"))
              .put("description",new JSONObject().put("bad",true)).put("source",src);
            JSONObject list=PlaylistResponse.collection(body(src,1,1,new JSONArray().put(row)),src,1);
            JSONObject out=list.getJSONArray("list").getJSONObject(0);
            ok(out.get("id").equals(rawId)&&out.getString("author").equals("QA person")&&out.getString("desc").isEmpty(),src+" original ID type and nested author retained; object description not shown");
        }
        // Identical structural shape to real failed public Kuwo detail: no user content.
        JSONObject unavailable=body("kw",1,0,new JSONArray()).put("limit",1000).put("info",new JSONObject()
           .put("name","").put("img","").put("desc","").put("author","").put("play_count",""));
        rejects(()->PlaylistResponse.detail(unavailable,"kw",1),detailError,"real Kuwo HTTP200 all-empty detail shape rejected");
        rejects(()->PlaylistResponse.detail(body("kw",1,5,new JSONArray()).put("info",new JSONObject().put("name","Known playlist")),"kw",1),detailError,"positive total plus empty first page rejected even with title");
        ok(PlaylistResponse.detail(body("kw",1,0,new JSONArray()).put("info",new JSONObject().put("name","Confirmed empty")),"kw",1).getJSONArray("list").length()==0,"real metadata proves genuine empty playlist");
        ok(PlaylistResponse.detail(body("kw",1,0,new JSONArray()).put("info",new JSONObject().put("author","Verified owner")),"kw",1).getString("author").equals("Verified owner"),"effective metadata also establishes genuine empty list");
        rejects(()->PlaylistResponse.detail(body("kw",1,0,new JSONArray()).put("info",new JSONObject().put("play_count",0)),"kw",1),detailError,"play count zero alone not genuine metadata");
        ok(PlaylistResponse.detail(body("kw",2,100,new JSONArray()),"kw",2).getJSONArray("list").length()==0,"later empty page allowed for upper-layer total reconciliation");
        rejects(()->PlaylistResponse.detail(new JSONObject().put("list",new JSONObject()),"kw",1),detailError,"missing/incorrect array shape rejected");
        rejects(()->PlaylistResponse.detail(body("tx",1,1,new JSONArray().put(song("tx"))),"kw",1),detailError,"response source mismatch rejected");
        rejects(()->PlaylistResponse.detail(body("kw",2,1,new JSONArray().put(song("kw"))),"kw",1),detailError,"response page mismatch rejected");
        rejects(()->PlaylistResponse.detail(body("kw",1,1,new JSONArray().put("bad")),"kw",1),detailError,"nonobject row rejected");
        rejects(()->PlaylistResponse.detail(body("kw",1,1,new JSONArray().put(song("tx"))),"kw",1),detailError,"item source mismatch rejected");
        rejects(()->PlaylistResponse.detail(body("kw",1,1,new JSONArray().put(song("kw"))).put("error",new JSONObject().put("message","private-server-error")),"kw",1),detailError,"server error object safely generalized");
        rejects(()->PlaylistResponse.detail(body("kw",1,1,new JSONArray().put(song("kw"))).put("success",false),"kw",1),detailError,"explicit failure response rejected");
        rejects(()->PlaylistResponse.collection(body("wy",1,0,new JSONArray().put(new JSONObject().put("id","x").put("name","qa"))),"wy",1),listError,"total inconsistent with rows rejected");
        rejects(()->PlaylistResponse.collection(body("wy",1,4,new JSONArray()),"wy",1),listError,"positive total plus empty first list rejected");
        ok(PlaylistResponse.collection(body("wy",1,0,new JSONArray()),"wy",1).getJSONArray("list").length()==0,"genuine empty category/search accepted");
        rejects(()->PlaylistResponse.collection(body("wy",1,1,new JSONArray().put(new JSONObject().put("id",true).put("name","qa"))),"wy",1),listError,"boolean ID rejected");
        rejects(()->PlaylistResponse.collection(body("wy",1,1,new JSONArray().put(new JSONObject().put("id","{}").put("name","qa"))),"wy",1),listError,"serialized-object ID rejected");
        rejects(()->PlaylistResponse.collection(body("wy",1,1,new JSONArray().put(new JSONObject().put("id","id").put("name",new JSONObject()))),"wy",1),listError,"invalid visible title rejected");
        JSONObject fixture=new JSONObject().put("name","QA fixture").put("desc","Synthetic").put("total",1).put("list",new JSONArray().put(new JSONObject().put("name","metadata only").put("songmid","qa")));
        JSONObject result=PlaylistResponse.detail(fixture,"mg",1);
        ok(result.getString("source").equals("mg")&&result.getInt("page")==1&&result.getJSONArray("list").getJSONObject(0).getString("source").equals("mg"),"legacy fixture without optional source/page fields normalized without guessing");
        System.out.println("PASS_COUNT="+count);
    }
}
