package com.ttmusic.app;

import android.content.Context;
import android.content.Intent;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

/**
 * 小迪语音点歌的搜索、匹配与播放池兜底逻辑。
 */
final class VoiceSearch {
    private static final Random RANDOM = new Random();

    private VoiceSearch() {
    }

    static void handleSearch(final Context context, String keyword, String artist, String tags) {
        if (context == null) return;
        final Context appCtx = context.getApplicationContext();
        final String art = notBlank(artist) ? artist.trim() : null;
        String w = notBlank(keyword) ? stripPlayPrefix(keyword)
                : (notBlank(tags) ? stripPlayPrefix(tags) : null);
        final String word = notBlank(w) ? w.trim() : null;

        if (word == null && art == null) {
            App.toast("正在为你随机播放歌曲");
            playRandomFallback(appCtx);
            return;
        }

        App.bg(() -> {
            try {
                if (word != null) {
                    resolveByWord(appCtx, art, word);
                } else {
                    resolveByArtist(appCtx, art);
                }
            } catch (Throwable t) {
                App.toast("语音点歌失败：" + App.errMsg(t));
            }
        });
    }

    private static void resolveByWord(Context context, String art, String word) {
        List<Song> result = aggregate(word, art);
        if (result.isEmpty() && word.length() > 1 && isStickyLead(word)) {
            String cut = word.substring(1).trim();
            if (!cut.isEmpty()) result = aggregate(cut, art);
        }
        if (result.isEmpty() && art != null) {
            List<Song> byArtist = searchPool(art, art);
            if (!byArtist.isEmpty()) {
                App.toast("未找到《" + word + "》，按歌手随机播放 " + byArtist.size() + " 首");
                playPool(context, byArtist);
                return;
            }
        }
        if (result.isEmpty()) {
            App.toast("未找到歌曲：" + word);
            return;
        }
        Song first = result.get(0);
        App.toast("即将播放：" + first.name + (first.singer.isEmpty() ? "" : " - " + first.singer));
        playPool(context, result, 0);
    }

    private static void resolveByArtist(Context context, String art) {
        if (art == null) return;
        List<Song> pool = searchPool(art, art);
        if (pool.isEmpty()) {
            App.toast("未找到歌手：" + art);
            return;
        }
        App.toast("按歌手播放 " + pool.size() + " 首：" + art);
        playPool(context, pool);
    }

    private static List<Song> aggregate(String word, String art) {
        JSONArray arr = Api.aggregateSearch(word, 1);
        if (arr == null || arr.length() == 0) {
            if (art != null) {
                arr = Api.aggregateSearch(art + " " + word, 1);
            } else {
                arr = new JSONArray();
            }
        } else if (art != null) {
            // 歌手+歌名组合词往往比纯歌名更容易命中正确版本，合并后再统一排序
            JSONArray extra = Api.aggregateSearch(art + " " + word, 1);
            if (extra != null && extra.length() > 0) {
                for (int i = 0; i < extra.length(); i++) {
                    arr.put(extra.opt(i));
                }
            }
        }
        return rank(arr, word, art);
    }

    private static List<Song> searchPool(String query, String art) {
        JSONArray arr = Api.aggregateSearch(query, 1);
        List<Song> ranked = rank(arr, null, art);
        if (!ranked.isEmpty()) return ranked;
        List<Song> all = new ArrayList<>();
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null) all.add(new Song(o));
            }
        }
        return all;
    }

    private static List<Song> rank(JSONArray arr, String word, String art) {
        if (arr == null || arr.length() == 0) return new ArrayList<>();
        String w = normalize(word);
        String a = normalize(art);
        List<Song> out = new ArrayList<>();
        final List<Integer> scores = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            Song s = new Song(o);
            int score = score(s, w, a);
            if (score <= 0) continue;
            out.add(s);
            scores.add(score);
        }
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < out.size(); i++) order.add(i);
        Collections.sort(order, new Comparator<Integer>() {
            @Override
            public int compare(Integer x, Integer y) {
                int c = Integer.compare(scores.get(y), scores.get(x));
                if (c != 0) return c;
                return x.compareTo(y);
            }
        });
        List<Song> sorted = new ArrayList<>();
        for (int i = 0; i < order.size() && i < 40; i++) sorted.add(out.get(order.get(i)));
        return sorted;
    }

    private static int score(Song s, String w, String a) {
        String n = normalize(s.name);
        String singer = normalize(s.singer);
        int score = 0;
        if (!w.isEmpty()) {
            if (n.equals(w)) score += 100;
            else if (n.startsWith(w)) score += 75;
            else if (n.contains(w)) score += 55;
            else if (n.length() >= 2 && w.contains(n)) score += 40;
        }
        if (!a.isEmpty()) {
            if (singer.equals(a)) score += 60;
            else if (singer.contains(a)) score += 45;
            else if (a.contains(singer) && singer.length() >= 2) score += 25;
        }
        // 有歌手且歌名已命中时，歌手也应尽量匹配
        if (!w.isEmpty() && !a.isEmpty()) {
            if (n.contains(w) && singer.contains(a)) score += 30;
        }
        return score;
    }

    static void playRandomFallback(final Context context) {
        if (context == null) return;
        final Context appCtx = context.getApplicationContext();
        App.bg(() -> playRandomFallbackBg(appCtx));
    }

    private static void playRandomFallbackBg(Context context) {
        List<Song> pool = loadUserPool(context, null);
        if (pool.isEmpty()) {
            JSONArray hot = Api.hotSearch("tx");
            String word = null;
            if (hot != null && hot.length() > 0) {
                int start = RANDOM.nextInt(hot.length());
                for (int i = 0; i < hot.length(); i++) {
                    String v = hot.optString((start + i) % hot.length(), "").trim();
                    if (!v.isEmpty()) {
                        word = v;
                        break;
                    }
                }
            }
            if (word != null) {
                pool = searchPool(word, null);
            }
        }
        if (pool.isEmpty()) {
            App.toast("没有可播放的歌曲");
            return;
        }
        playPool(context, pool);
    }

    static void playFavorite(final Context context) {
        if (Prefs.manualLogout()) {
            App.toast("请先打开 Yin-Music 登录账号");
            openMainActivity(context);
            return;
        }
        App.bg(() -> {
            try {
                AutoLogin.ensureTokenBlocking();
            } catch (Exception e) {
                App.toast("自动登录失败：" + App.errMsg(e));
                App.ui(() -> openMainActivity(context));
                return;
            }
            List<Song> pool = loadUserPool(context, "love");
            if (pool.isEmpty()) {
                App.toast("我的收藏里还没有歌曲");
                return;
            }
            App.toast("播放我的收藏 " + pool.size() + " 首");
            playPool(context, pool);
        });
    }

    static void playLately(final Context context) {
        if (Prefs.manualLogout()) {
            App.toast("请先打开 Yin-Music 登录账号");
            openMainActivity(context);
            return;
        }
        App.bg(() -> {
            try {
                AutoLogin.ensureTokenBlocking();
            } catch (Exception e) {
                App.toast("自动登录失败：" + App.errMsg(e));
                App.ui(() -> openMainActivity(context));
                return;
            }
            List<Song> pool = loadUserPool(context, "default");
            if (pool.isEmpty()) {
                App.toast("播放记录里还没有歌曲");
                return;
            }
            App.toast("播放最近记录 " + pool.size() + " 首");
            playPool(context, pool);
        });
    }

    private static List<Song> loadUserPool(Context context, String listId) {
        try {
            JSONObject d = ListStore.data;
            if (d == null || (!"love".equals(listId) && !"default".equals(listId))) {
                d = ListStore.normalize(Api.getLists());
                ListStore.data = d;
            }
            if ("love".equals(listId)) return ListStore.songs(d, "love");
            if ("default".equals(listId)) return ListStore.songs(d, "default");
            List<Song> love = ListStore.songs(d, "love");
            if (!love.isEmpty()) return love;
            return ListStore.songs(d, "default");
        } catch (Throwable t) {
            return new ArrayList<>();
        }
    }

    private static void playPool(Context context, List<Song> pool) {
        int start = pool.size() <= 1 ? 0 : RANDOM.nextInt(pool.size());
        playPool(context, pool, start);
    }

    private static void playPool(Context context, List<Song> pool, int index) {
        if (pool == null || pool.isEmpty()) return;
        int safe = Math.max(0, Math.min(index, pool.size() - 1));
        PlayerService.playQueue(context, pool, safe);
    }

    private static String stripPlayPrefix(String raw) {
        String s = raw == null ? "" : raw.trim();
        String[] prefixes = {"播放一下", "播放", "给我播放", "我想听", "想听", "来一首", "来首",
                "放一首", "放首", "听听", "来听"};
        for (String p : prefixes) {
            if (s.startsWith(p)) return s.substring(p.length()).trim();
        }
        String lower = s.toLowerCase();
        String[] en = {"play:", "play ", "song ", "search "};
        for (String p : en) {
            if (lower.startsWith(p)) return s.substring(p.length()).trim();
        }
        return s;
    }

    private static boolean isStickyLead(String word) {
        if (word == null || word.isEmpty()) return false;
        char c = word.charAt(0);
        return c == '放' || c == '播' || c == '听' || c == '来';
    }

    private static boolean notBlank(String s) {
        return s != null && !s.trim().isEmpty();
    }

    private static String normalize(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isLetterOrDigit(c)) sb.append(Character.toLowerCase(c));
        }
        return sb.toString();
    }

    static void openMainActivity(Context context) {
        try {
            Intent launch = new Intent().setClassName(context.getPackageName(),"com.olbyine.music.MainActivity");
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            context.startActivity(launch);
        } catch (Throwable ignored) {
        }
    }
}
