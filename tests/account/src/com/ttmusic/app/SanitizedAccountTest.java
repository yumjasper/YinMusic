package com.ttmusic.app;
public final class SanitizedAccountTest {
 static int tests;
 static void ok(boolean b,String desc){if(!b)throw new AssertionError(desc); tests++;System.out.println("PASS "+desc);}
 public static void main(String[] args) throws Exception {
   ok(Prefs.server().isEmpty()&&!Prefs.loggedIn(),"fresh no configured endpoint/no logged in");
   try {Api.raw("GET","/unused",null,false,true,100);throw new AssertionError("network attempted");} catch(Api.ApiException e){ok(e.code==400,"actual Api.raw blocks missing server before URL/openConnection");}
   // A previous installation with a legacy token but no explicitly configured endpoint.
   Prefs.put("username","old-test-user");Prefs.put("token","old-test-token");
   ok(!Prefs.loggedIn()&&Prefs.username().equals("old-test-user")&&Prefs.token().equals("old-test-token"),"legacy orphan token not reused or silently deleted");
   try {AutoLogin.ensureTokenBlocking();throw new AssertionError("legacy token used");}catch(Exception e){ok(true,"legacy token blocked until server configured");}
   Prefs.put("server","https://example.invalid/path/");
   ok(Prefs.loggedIn()&&Prefs.server().equals("https://example.invalid/path"),"explicit server/token preserved and normalized");
   ok(AutoLogin.ensureTokenBlocking().equals("old-test-token"),"explicit token reused");
   Prefs.put("quality","lossless"); Prefs.put("allowDefaultAccountRefresh","1");
   ok(!AutoLogin.canAutoLogin(),"legacy renew option cannot activate auto login");
   ok(!AutoLogin.relogin("old-test-token")&&Prefs.token().isEmpty()&&Prefs.username().equals("old-test-user")&&Prefs.get("quality","").equals("lossless"),"matching expired token removed, username/settings retained");
   Prefs.put("token","fresh-test-token");
   ok(AutoLogin.relogin("old-test-token")&&Prefs.token().equals("fresh-test-token"),"concurrent successful manual login is preserved");
   ok(!AutoLogin.relogin(""),"empty failed token does not allow retry");
   int[] called={0};AutoLogin.ensureAsync(()->called[0]++);ok(called[0]==1,"legacy async callback completes without background login");
   Prefs.put("server","");ok(!Prefs.loggedIn()&&Prefs.token().equals("fresh-test-token"),"orphan token inaccessible after endpoint blanked");
   System.out.println("PASS_COUNT="+tests);
 }
}