package com.ttmusic.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 用户歌单 / 收藏 / 播放记录数据层（对应 TT-Music 服务端 /api/user/list）。
 */
public final class ListStore {
    public interface Cb {
        void done(boolean ok, String msg);
    }

    public interface ListCb {
        void done(boolean ok, String msg, String listId);
    }

    private interface Mutator {
        void run(JSONObject d) throws Exception;
    }

    private static final ExecutorService single = Executors.newSingleThreadExecutor();
    public static volatile JSONObject data;

    private ListStore() {
    }

    public static JSONObject normalize(JSONObject o) {
        JSONObject d = o == null ? new JSONObject() : o;
        try {
            if (!(d.opt("defaultList") instanceof JSONArray)) d.put("defaultList", new JSONArray());
            if (!(d.opt("loveList") instanceof JSONArray)) d.put("loveList", new JSONArray());
            if (!(d.opt("userList") instanceof JSONArray)) d.put("userList", new JSONArray());
        } catch (Throwable ignored) {
        }
        return d;
    }

    public static JSONArray arr(JSONObject d, String listId) {
        if (d == null || listId == null) return new JSONArray();
        if ("default".equals(listId)) {
            JSONArray a = d.optJSONArray("defaultList");
            return a == null ? new JSONArray() : a;
        }
        if ("love".equals(listId)) {
            JSONArray a = d.optJSONArray("loveList");
            return a == null ? new JSONArray() : a;
        }
        JSONObject ul = findUserList(d, listId);
        if (ul == null) return new JSONArray();
        JSONArray a = ul.optJSONArray("list");
        return a == null ? new JSONArray() : a;
    }

    public static JSONObject findUserList(JSONObject d, String listId) {
        if (d == null || listId == null) return null;
        JSONArray ul = d.optJSONArray("userList");
        if (ul == null) return null;
        for (int i = 0; i < ul.length(); i++) {
            JSONObject o = ul.optJSONObject(i);
            if (o != null && listId.equals(o.optString("id"))) return o;
        }
        return null;
    }

    public static void setList(JSONObject d, String listId, JSONArray arr) throws Exception {
        if ("default".equals(listId)) {
            d.put("defaultList", arr);
        } else if ("love".equals(listId)) {
            d.put("loveList", arr);
        } else {
            JSONObject ul = findUserList(d, listId);
            if (ul == null) throw new Exception("歌单不存在");
            ul.put("list", arr);
        }
    }

    public static String listName(JSONObject d, String listId) {
        if ("default".equals(listId)) return "播放记录";
        if ("love".equals(listId)) return "我的收藏";
        JSONObject ul = findUserList(d, listId);
        return ul == null ? "歌单" : ul.optString("name", "歌单");
    }

    public static int count(JSONObject d, String listId) {
        return arr(d, listId).length();
    }

    public static List<Song> songs(JSONObject d, String listId) {
        List<Song> out = new ArrayList<>();
        JSONArray a = arr(d, listId);
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null) out.add(new Song(o));
        }
        return out;
    }

    private static boolean same(JSONObject stored, String key) {
        if (stored == null || key == null || key.isEmpty()) return false;
        String sid = stored.optString("id", "");
        if (sid.equals(key)) return true;
        return new Song(stored).key().equals(key);
    }

    public static boolean isLoved(Song song) {
        if (song == null || data == null) return false;
        JSONArray a = arr(data, "love");
        String k = song.key();
        for (int i = 0; i < a.length(); i++) {
            if (same(a.optJSONObject(i), k)) return true;
        }
        return false;
    }

    public static boolean contains(JSONObject d, String listId, String key) {
        JSONArray a = arr(d, listId);
        for (int i = 0; i < a.length(); i++) {
            if (same(a.optJSONObject(i), key)) return true;
        }
        return false;
    }

    private static void postCb(final Cb cb, final boolean ok, final String msg) {
        if (cb == null) return;
        App.ui(() -> cb.done(ok, msg == null ? "" : msg));
    }

    private static void postListCb(final ListCb cb, final boolean ok, final String msg, final String listId) {
        if (cb == null) return;
        App.ui(() -> cb.done(ok, msg == null ? "" : msg, listId));
    }

    private static void maybeLogout(Throwable e) {
        if (e instanceof Api.ApiException && ((Api.ApiException) e).code == 401) Prefs.logout();
    }

    public static void refresh(final Cb cb) {
        single.execute(() -> {
            try {
                AutoLogin.ensureTokenBlocking();
                JSONObject d = normalize(Api.getLists());
                data = d;
                postCb(cb, true, "");
            } catch (Exception e) {
                maybeLogout(e);
                postCb(cb, false, App.errMsg(e));
            }
        });
    }

    private static void mutate(final Mutator m, final Cb cb) {
        single.execute(() -> {
            try {
                AutoLogin.ensureTokenBlocking();
                JSONObject d = normalize(Api.getLists());
                m.run(d);
                Api.saveLists(d);
                data = d;
                postCb(cb, true, "");
            } catch (Exception e) {
                maybeLogout(e);
                postCb(cb, false, App.errMsg(e));
            }
        });
    }

    public static void addSong(final String listId, final Song song, final Cb cb) {
        final JSONObject st = song.toStorageJson();
        final String sid = st.optString("id", song.key());
        mutate(d -> {
            if (contains(d, listId, sid)) throw new Exception("歌曲已在「" + listName(d, listId) + "」中");
            JSONArray arr = arr(d, listId);
            JSONArray na = new JSONArray();
            na.put(st);
            for (int i = 0; i < arr.length(); i++) na.put(arr.opt(i));
            setList(d, listId, na);
        }, cb);
    }

    public static void removeSong(final String listId, final String songKey, final Cb cb) {
        mutate(d -> {
            JSONArray arr = arr(d, listId);
            JSONArray na = new JSONArray();
            boolean removed = false;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null && same(o, songKey)) {
                    removed = true;
                    continue;
                }
                if (o != null) na.put(o);
            }
            if (!removed) throw new Exception("歌曲不在列表中");
            setList(d, listId, na);
        }, cb);
    }

    public static void toggleLove(final Song song, final Cb cb) {
        final JSONObject st = song.toStorageJson();
        final String sid = st.optString("id", song.key());
        mutate(d -> {
            JSONArray arr = arr(d, "love");
            JSONArray na = new JSONArray();
            boolean existed = false;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null && same(o, sid)) {
                    existed = true;
                    continue;
                }
                if (o != null) na.put(o);
            }
            if (existed) {
                setList(d, "love", na);
            } else {
                JSONArray nn = new JSONArray();
                nn.put(st);
                for (int i = 0; i < na.length(); i++) nn.put(na.opt(i));
                setList(d, "love", nn);
            }
        }, cb);
    }

    public static void createList(final String name, final ListCb cb) {
        final String trimmed = name == null ? "" : name.trim();
        if (trimmed.isEmpty()) {
            postListCb(cb, false, "请输入歌单名称", null);
            return;
        }
        final String newId = "ul_" + System.currentTimeMillis();
        mutate(d -> {
            JSONArray ul = d.optJSONArray("userList");
            for (int i = 0; i < ul.length(); i++) {
                JSONObject o = ul.optJSONObject(i);
                if (o != null && trimmed.equals(o.optString("name"))) throw new Exception("已存在同名歌单");
            }
            JSONObject nl = new JSONObject();
            nl.put("id", newId);
            nl.put("name", trimmed);
            nl.put("list", new JSONArray());
            ul.put(nl);
        }, null);
        // 通过单独队列任务返回结果，保证与写入顺序一致
        single.execute(() -> {
            boolean ok = data != null && findUserList(data, newId) != null;
            postListCb(cb, ok, ok ? "" : "创建歌单失败", ok ? newId : null);
        });
    }

    public static void createListAndAdd(final String name, final Song song, final ListCb cb) {
        final String trimmed = name == null ? "" : name.trim();
        if (trimmed.isEmpty()) {
            postListCb(cb, false, "请输入歌单名称", null);
            return;
        }
        final String newId = "ul_" + System.currentTimeMillis();
        final JSONObject st = song == null ? null : song.toStorageJson();
        mutate(d -> {
            JSONArray ul = d.optJSONArray("userList");
            for (int i = 0; i < ul.length(); i++) {
                JSONObject o = ul.optJSONObject(i);
                if (o != null && trimmed.equals(o.optString("name"))) throw new Exception("已存在同名歌单");
            }
            JSONObject nl = new JSONObject();
            nl.put("id", newId);
            nl.put("name", trimmed);
            JSONArray list = new JSONArray();
            if (st != null) list.put(st);
            nl.put("list", list);
            ul.put(nl);
        }, null);
        single.execute(() -> {
            boolean ok = data != null && findUserList(data, newId) != null;
            postListCb(cb, ok, ok ? "" : "创建歌单失败", ok ? newId : null);
        });
    }

    /** Native cloud list mutations for the reused Compose playlist UI. The same
     * serial get->validate->save transaction protects all existing metadata. */
    public static void renameUserList(String listId,String newName,Cb cb){
        String name=newName==null?"":newName.trim();if(name.isEmpty()||name.length()>120||"default".equals(listId)||"love".equals(listId)){postCb(cb,false,"歌单名称或类型不支持重命名");return;}
        mutate(d->{JSONObject list=findUserList(d,listId);if(list==null)throw new Exception("歌单不存在");JSONArray rows=d.optJSONArray("userList");for(int i=0;i<rows.length();i++){JSONObject row=rows.optJSONObject(i);if(row!=null&&!listId.equals(row.optString("id"))&&name.equals(row.optString("name")))throw new Exception("已存在同名歌单");}list.put("name",name);},cb);
    }
    public static void addSongs(String listId,List<Song> songs,Cb cb){
        if(songs==null||songs.isEmpty()){postCb(cb,false,"没有可添加的曲目");return;}
        final List<JSONObject> additions=new ArrayList<>();for(Song song:songs)if(song!=null&&!song.key().isEmpty())additions.add(song.toStorageJson());
        mutate(d->{JSONArray before=arr(d,listId);JSONArray out=new JSONArray();java.util.HashSet<String> known=new java.util.HashSet<>();for(int i=0;i<before.length();i++){JSONObject row=before.optJSONObject(i);if(row==null)throw new Exception("现有歌单记录损坏，未修改");known.add(new Song(row).key());known.add(row.optString("id"));}int added=0;for(JSONObject row:additions){String id=row.optString("id",new Song(row).key());if(!known.contains(id)&&!known.contains(new Song(row).key())){out.put(row);known.add(id);known.add(new Song(row).key());added++;}}if(added==0)throw new Exception("曲目已在歌单中");for(int i=0;i<before.length();i++)out.put(before.get(i));setList(d,listId,out);},cb);
    }
    public static void removeSongs(String listId,List<String> keys,Cb cb){
        if(keys==null||keys.isEmpty()){postCb(cb,false,"没有可移除的曲目");return;}final List<String> requested=new ArrayList<>(keys);
        mutate(d->{JSONArray before=arr(d,listId),out=new JSONArray();int removed=0;for(int i=0;i<before.length();i++){JSONObject row=before.optJSONObject(i);if(row==null)throw new Exception("现有歌单记录损坏，未修改");boolean match=false;for(String key:requested)if(same(row,key)){match=true;break;}if(match)removed++;else out.put(row);}if(removed==0)throw new Exception("曲目不在歌单中");setList(d,listId,out);},cb);
    }
    /** Reject stale or incomplete permutations rather than dropping concurrent
     * additions, duplicate legacy rows, extra JSON fields or account lists. */
    static JSONArray exactSongOrder(JSONArray before,List<String> order)throws Exception{
        if(before==null||order==null||before.length()!=order.size())throw new Exception("歌单已变化，请刷新后排序");
        boolean[] used=new boolean[before.length()];JSONArray out=new JSONArray();
        for(String key:order){int found=-1;for(int i=0;i<before.length();i++){JSONObject row=before.optJSONObject(i);if(!used[i]&&row!=null&&same(row,key)){found=i;break;}}if(found<0)throw new Exception("歌单已变化，请刷新后排序");used[found]=true;out.put(before.get(found));}return out;
    }
    public static void reorderSongs(String listId,List<String> order,Cb cb){
        if("default".equals(listId)){postCb(cb,false,"播放记录按时间顺序维护");return;}final List<String> requested=new ArrayList<>(order);mutate(d->setList(d,listId,exactSongOrder(arr(d,listId),requested)),cb);
    }
    public static void reorderUserLists(List<String> order,Cb cb){
        final List<String> requested=new ArrayList<>(order);mutate(d->{JSONArray before=d.optJSONArray("userList");if(before==null||before.length()!=requested.size())throw new Exception("歌单列表已变化，请刷新后排序");java.util.HashSet<String> used=new java.util.HashSet<>();JSONArray out=new JSONArray();for(String id:requested){if(!used.add(id))throw new Exception("重复歌单ID");JSONObject row=findUserList(d,id);if(row==null)throw new Exception("歌单列表已变化，请刷新后排序");out.put(row);}d.put("userList",out);},cb);
    }
    public static void deleteList(final String listId, final Cb cb) {
        if ("default".equals(listId) || "love".equals(listId)) {
            postCb(cb, false, "该列表不可删除");
            return;
        }
        mutate(d -> {
            JSONArray ul = d.optJSONArray("userList");
            JSONArray na = new JSONArray();
            boolean removed = false;
            for (int i = 0; i < ul.length(); i++) {
                JSONObject o = ul.optJSONObject(i);
                if (o != null && listId.equals(o.optString("id"))) {
                    removed = true;
                    continue;
                }
                if (o != null) na.put(o);
            }
            if (!removed) throw new Exception("歌单不存在");
            d.put("userList", na);
        }, cb);
    }

    /**
     * 播放歌曲时静默写入“播放记录”（defaultList），失败不影响播放。
     */
    public static void recordPlay(final Song song) {
        if (song == null || !Prefs.loggedIn()) return;
        final JSONObject st = song.toStorageJson();
        final String sid = st.optString("id", song.key());
        single.execute(() -> {
            try {
                JSONObject d = normalize(Api.getLists());
                JSONArray arr = arr(d, "default");
                JSONArray na = new JSONArray();
                na.put(st);
                for (int i = 0; i < arr.length() && na.length() < 300; i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o != null && !same(o, sid)) na.put(o);
                }
                setList(d, "default", na);
                Api.saveLists(d);
                data = d;
            } catch (Throwable ignored) {
            }
        });
    }
}
