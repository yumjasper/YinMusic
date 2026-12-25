package com.ttmusic.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;

final class PlaybackSnapshot {
    private static final String KEY = "playbackSnapshot";
    private static final int LIMIT = 80;

    private PlaybackSnapshot() {}

    static void checkpoint(Song song,int ms) {
        if (song==null) return;
        try {
            Prefs.put("playbackPosition",new JSONObject().put("id",song.key())
                    .put("ms",Math.max(0,ms)).toString());
        } catch (Exception ignored) {}
    }

    static int position(Song song) {
        if (song==null) return 0;
        try {
            JSONObject last=new JSONObject(Prefs.get("playbackPosition",""));
            return song.key().equals(last.optString("id")) ? Math.max(0,last.optInt("ms")) : 0;
        } catch (Exception ignored) { return 0; }
    }

    static void save(List<Song> queue, int index) {
        if (index < 0 || index >= queue.size()) return;
        try {
            int start = Math.min(Math.max(index - LIMIT / 2, 0), Math.max(queue.size() - LIMIT, 0));
            JSONArray songs = new JSONArray();
            for (int i = start; i < Math.min(queue.size(), start + LIMIT); i++) {
                songs.put(queue.get(i).raw);
            }
            Prefs.put(KEY, new JSONObject().put("server", Prefs.server())
                    .put("index", index - start).put("songs", songs).toString());
        } catch (Exception ignored) {
        }
    }

    static void clear(){ Prefs.remove(KEY); Prefs.remove("playbackPosition"); }

    static int restore(List<Song> queue) {
        try {
            JSONObject snapshot = new JSONObject(Prefs.get(KEY, ""));
            if (!Prefs.server().equals(snapshot.optString("server"))) return -1;
            JSONArray songs = snapshot.getJSONArray("songs");
            int index = snapshot.getInt("index");
            if (index < 0 || index >= songs.length() || songs.length() > LIMIT) return -1;
            for (int i = 0; i < songs.length(); i++) queue.add(new Song(songs.getJSONObject(i)));
            return index;
        } catch (Exception ignored) {
            queue.clear();
            return -1;
        }
    }
}
