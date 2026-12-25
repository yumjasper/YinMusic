package com.ttmusic.app;
public final class SanitizedAccountTest {
 static int tests;
 static void ok(boolean b,String desc){if(!b)throw new AssertionError(desc);tests++;System.out.println("PASS "+desc);}
 public static void main(String[] args) throws Exception {
   // No network is opened in any test. The public default is checked only locally.
   App.data.clear();
   ok(!App.data.containsKey("server"),"initial storage lacks endpoint");
   Prefs.initializeConfiguration();
   String fixed=Prefs.DEFAULT_SERVER;
   ok(fixed.equals(Prefs.server())&&fixed.equals(App.data.get("server")),"authorized endpoint initialized and persisted");
   ok(!Prefs.loggedIn()&&Prefs.username().isEmpty()&&Prefs.token().isEmpty(),"no bundled credentials/no default login");
   ok(!AutoLogin.canAutoLogin(),"no bundled automatic login");
   // Update from old APK whose fallback was implicit, but account/token were explicit.
   App.data.clear(); Prefs.put("username","old-test-user");Prefs.put("token","old-test-token");Prefs.put("quality","lossless");
   Prefs.put("adminPass","synthetic-admin-value");
   Prefs.initializeConfiguration();
   ok(Prefs.loggedIn()&&fixed.equals(Prefs.server()),"legacy implicit endpoint restores persisted login");
   ok(Prefs.username().equals("old-test-user")&&Prefs.token().equals("old-test-token")&&Prefs.adminPass().equals("synthetic-admin-value"),"migration keeps explicit user/token/admin state");
   ok(!Prefs.configureServer(fixed+"/")&&Prefs.loggedIn(),"same endpoint save does not log out");
   Prefs.initializeConfiguration();
   ok(fixed.equals(App.data.get("server"))&&Prefs.token().equals("old-test-token")&&Prefs.get("quality","").equals("lossless"),"subsequent update idempotent");
   ok(AutoLogin.ensureTokenBlocking().equals("old-test-token"),"legacy callers reuse the same token");
   // Explicit offline choice must not cause network use or reset preferences.
   Prefs.put("server","");Prefs.initializeConfiguration();
   ok(Prefs.server().isEmpty()&&App.data.containsKey("server")&&!Prefs.loggedIn()&&Prefs.token().equals("old-test-token"),"explicit blank preserved without login");
   try {Api.raw("GET","/unused",null,false,true,100);throw new AssertionError("network attempted");}catch(Api.ApiException e){ok(e.code==400,"actual Api.raw blocks a blank endpoint before opening connection");}
   try {AutoLogin.ensureTokenBlocking();throw new AssertionError("orphan token used");}catch(Exception e){ok(true,"blank endpoint blocks token reuse");}
   // Previously explicit custom endpoint wins over new fixed fallback.
   App.data.clear();Prefs.put("server","https://Example.INVALID:443/path/");Prefs.put("username","custom-user");Prefs.put("token","custom-token");
   Prefs.initializeConfiguration();
   ok(Prefs.server().equals("https://example.invalid/path")&&Prefs.loggedIn()&&Prefs.token().equals("custom-token"),"custom URL/login unchanged across update");
   ok(!Prefs.configureServer("https://example.invalid/path/")&&Prefs.loggedIn(),"case/default port/trailing slash equivalent save");
   ok(Prefs.completeLogin(Prefs.server(),"custom-user","fresh-token"),"explicit successful login atomically persists user/token");
   ok(!App.data.containsKey("password")&&!App.data.containsKey("pass"),"ordinary account password never stored");
   Prefs.put("allowDefaultAccountRefresh","1");
   ok(!AutoLogin.canAutoLogin(),"legacy renewal flag cannot activate auto login");
   Prefs.ServerSession failed=Prefs.serverSession();
   ok(failed.server.equals("https://example.invalid/path")&&failed.token.equals("fresh-token"),"API snapshot binds token to configured endpoint");
   ok(Prefs.retryWithNewTokenOrExpire(failed)==false&&Prefs.token().isEmpty()&&Prefs.username().equals("custom-user"),"confirmed matching 401 retires only token; retains username");
   ok(Prefs.completeLogin(Prefs.server(),"custom-user","manual-reauth-token"),"manual reauthentication persists token");
   Prefs.ServerSession beforeReauth=Prefs.serverSession();
   Prefs.completeLogin(Prefs.server(),"custom-user","new-token");
   ok(Prefs.retryWithNewTokenOrExpire(beforeReauth)&&Prefs.token().equals("new-token"),"matching same-user concurrent fresh token preserved");
   Prefs.ServerSession oldServer=Prefs.serverSession();Prefs.put("adminPass","another-local-admin");
   ok(Prefs.configureServer("http://new.invalid:8080")&&!Prefs.loggedIn()&&Prefs.username().isEmpty()&&Prefs.adminPass().isEmpty(),"explicit different endpoint clears only prior service authentication");
   ok(!Prefs.completeLogin(oldServer.server,"custom-user","late-token"),"late login cannot attach old-token response to new endpoint");
   Prefs.completeLogin(Prefs.server(),"new-user","new-endpoint-token");
   ok(!Prefs.retryWithNewTokenOrExpire(oldServer)&&Prefs.token().equals("new-endpoint-token"),"old endpoint 401 cannot invalidate or retry new endpoint login");
   Prefs.ServerSession oldAccount=Prefs.serverSession();
   Prefs.completeLogin(Prefs.server(),"other-user","other-account-token");
   ok(!Prefs.retryWithNewTokenOrExpire(oldAccount)&&Prefs.token().equals("other-account-token"),"old account 401 never retries or invalidates a changed account");
   ok(!AutoLogin.relogin("")&&Prefs.token().equals("other-account-token"),"empty failed token does not retry");
   ok(Prefs.normalizeServer("https://user:pass@example.invalid").isEmpty()&&Prefs.normalizeServer("https://example.invalid/path?a=b").isEmpty()&&Prefs.normalizeServer("https://example.invalid#fragment").isEmpty(),"reject userinfo/query/fragment in configured endpoint");
   int[] called={0};AutoLogin.ensureAsync(()->called[0]++);ok(called[0]==1,"legacy async callback remains local");
   Prefs.initializeConfiguration();
   ok(Prefs.server().equals("http://new.invalid:8080")&&Prefs.username().equals("other-user")&&Prefs.token().equals("other-account-token"),"another update keeps explicit current server and account");
   System.out.println("PASS_COUNT="+tests);
 }
}
