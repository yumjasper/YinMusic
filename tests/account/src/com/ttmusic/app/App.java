package com.ttmusic.app;
import android.content.*; import java.util.*;
public final class App {
 static final Map<String,String> data=new HashMap<>();
 static final Context c=new Context(){public SharedPreferences getSharedPreferences(String n,int m){return new SharedPreferences(){
  public String getString(String k,String d){return data.getOrDefault(k,d);}
  public Editor edit(){return new Editor(){ public Editor putString(String k,String v){data.put(k,v);return this;}public Editor remove(String k){data.remove(k);return this;}public void apply(){} };}
 };}};
 public static Context ctx(){return c;} public static void ui(Runnable r){r.run();} public static String errMsg(Throwable t){return String.valueOf(t.getMessage());}
}