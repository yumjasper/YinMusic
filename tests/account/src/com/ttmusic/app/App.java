package com.ttmusic.app;
import android.content.*; import java.util.*;
public final class App {
 static final Map<String,String> data=new HashMap<>();
 static final Context c=new Context(){public SharedPreferences getSharedPreferences(String n,int m){return new SharedPreferences(){
  public String getString(String k,String d){synchronized(data){return data.getOrDefault(k,d);}}
  public boolean contains(String k){synchronized(data){return data.containsKey(k);}}
  public Editor edit(){return new Editor(){
    final Map<String,String> pending=new HashMap<>(); final Set<String> removed=new HashSet<>();
    public Editor putString(String k,String v){pending.put(k,v);removed.remove(k);return this;}
    public Editor remove(String k){removed.add(k);pending.remove(k);return this;}
    public void apply(){synchronized(data){removed.forEach(data::remove);data.putAll(pending);}}
  };}
 };}};
 public static Context ctx(){return c;} public static void ui(Runnable r){r.run();} public static String errMsg(Throwable t){return String.valueOf(t.getMessage());}
}
