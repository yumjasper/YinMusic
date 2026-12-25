package com.ttmusic.app;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 搜索结果“原唱”识别。
 *
 * TT-Music 各平台搜索接口不返回原唱/翻唱字段，因此这里根据同一首歌在多个平台的
 * 排名、版本后缀（Live/伴奏/DJ/翻唱等）、标题里明示的原唱信息做综合判定：
 *  - 同一艺人（含别名、繁简、常见错别字）在所有平台的同名结果聚合打分；
 *  - 排名越靠前、覆盖平台越多、时长越一致，越可能是原唱；
 *  - 明确写了 cover/翻自/原唱：xxx 的结果算作翻唱，并给被翻唱艺人少量加分；
 *  - 标题写“原版/官方版”的录音室版本少量加分。
 *
 * 判定后给 Song 打上标签：原唱（绿色）、翻唱、现场、伴奏、DJ/Remix/片段。
 */
public final class OriginalDetector {
    private static final String VARIANT_NONE = "";
    private static final String VARIANT_LIVE = "LIVE";
    private static final String VARIANT_INST = "INST";
    private static final String VARIANT_REMIX = "REMIX";
    private static final String VARIANT_ALTER = "ALTER";

    private static final Pattern BRACKETS = Pattern.compile("\\([^()]*\\)|\\[[^\\[\\]]*\\]|【[^【】]*】|<[^<>]*>");
    private static final Pattern PARENS = Pattern.compile("\\(([^()]*)\\)");
    private static final Pattern TRAILING_DASH = Pattern.compile("\\s+-\\s+.*$");
    private static final Pattern ARTIST_SPLIT = Pattern.compile("[/、,，&+;；]|\\s+(?i:feat\\.?|ft\\.?)\\s+");
    private static final Pattern MENTION = Pattern.compile("(?:原唱|原唱歌手|cover|翻自|翻唱自|翻唱)\\s*[:：\\-]?\\s*([^()\\[\\]【】,，;；/|]+)", Pattern.CASE_INSENSITIVE);
    private static final Pattern MENTION_SUFFIX = Pattern.compile("(?:的)?(?:版本|版|歌曲|作品)$");

    private static final Pattern LIVE_RE = Pattern.compile("live|现场|演唱会|音乐会|巡演|巡回|跨年|春晚|歌会|晚会|盛典|音乐节|演出|第[一二三四五六七八九十百0-9]+期|歌手|天赐的声音|中国好声音|梦想的声音|我们的歌|蒙面唱将|快乐大本营|时光音乐会|乘风破浪|披荆斩棘|声生不息|百分百歌手|来看我们的演唱会|unplugged", Pattern.CASE_INSENSITIVE);
    private static final Pattern INST_RE = Pattern.compile("伴奏|纯音乐|instrumental|karaoke|消音|伴唱|\\binst\\b|钢琴|吉他|古筝|二胡|笛子|八音盒|口琴|哼唱|弦乐|小提琴|大提琴|器乐|轻音乐|民乐|管弦", Pattern.CASE_INSENSITIVE);
    private static final Pattern INST_EXCEPT = Pattern.compile("弹唱|清唱|演唱|cover|翻唱|原唱", Pattern.CASE_INSENSITIVE);
    private static final Pattern REMIX_RE = Pattern.compile("(?<![a-z])dj(?![a-z])|remix|混音|电音|舞曲|加速|降速|慢速|降调|升调|片段|铃声|抖音|热播|\\bbgm\\b|0\\.[5-9]x|1\\.[1-9]x|3d|环绕", Pattern.CASE_INSENSITIVE);
    private static final Pattern ALTER_RE = Pattern.compile("翻唱|翻自|cover|原唱|致敬|模仿|女声版|男声版|童声版|烟嗓版|深情版|伤感版|温柔版|治愈版|合唱版|对唱版|粤语版|国语版|日语版|英文版|纯享版|纯享|旧版|新版|重制|acoustic|remaster|single version|改编|清唱|弹唱|原版|氛围版|鼓点版|加长版|片段版|\\br&b\\b|rnb|摇滚|爵士|戏腔|古风版|民谣版", Pattern.CASE_INSENSITIVE);
    private static final Pattern ORIGINAL_TITLE_RE = Pattern.compile("原版|原唱版|官方版|正式版|正版", Pattern.CASE_INSENSITIVE);
    private static final Pattern REMIX_LABEL_RE = Pattern.compile("remix|混音", Pattern.CASE_INSENSITIVE);
    private static final Pattern DJ_LABEL_RE = Pattern.compile("dj|电音|舞曲", Pattern.CASE_INSENSITIVE);

    private static final String IGNORED_CHARS = "，,。.、·・-_—–'\"“”‘’!！?？:：;；/\\|&+~`@#$%^*()[]{}<>=";

    private OriginalDetector() {
    }

    private static String nfkc(String s) {
        return Normalizer.normalize(s == null ? "" : s, Normalizer.Form.NFKC);
    }

    private static String norm(String s) {
        String v = nfkc(s).toLowerCase(Locale.ROOT);
        StringBuilder sb = new StringBuilder(v.length());
        for (int i = 0; i < v.length(); i++) {
            char c = v.charAt(i);
            if (Character.isWhitespace(c)) continue;
            if (IGNORED_CHARS.indexOf(c) >= 0) continue;
            sb.append(c);
        }
        return sb.toString();
    }

    private static boolean containsHan(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 0x3400 && c <= 0x9FFF) return true;
        }
        return false;
    }

    private static boolean allHan(String s) {
        if (s.isEmpty()) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < 0x3400 || c > 0x9FFF) return false;
        }
        return true;
    }

    private static String baseTitle(String name) {
        String s = nfkc(name);
        for (int i = 0; i < 5; i++) {
            String t = BRACKETS.matcher(s).replaceAll(" ");
            if (t.equals(s)) break;
            s = t;
        }
        s = TRAILING_DASH.matcher(s).replaceAll(" ");
        return norm(s);
    }

    private static String origMention(String title) {
        Matcher m = MENTION.matcher(nfkc(title));
        if (!m.find()) return "";
        return MENTION_SUFFIX.matcher(m.group(1)).replaceAll("").trim();
    }

    private static String classify(String title) {
        String s = nfkc(title);
        if (LIVE_RE.matcher(s).find()) return VARIANT_LIVE;
        if (INST_RE.matcher(s).find() && !INST_EXCEPT.matcher(s).find()) return VARIANT_INST;
        if (REMIX_RE.matcher(s).find()) return VARIANT_REMIX;
        if (ALTER_RE.matcher(s).find()) return VARIANT_ALTER;
        return VARIANT_NONE;
    }

    private static List<String> artistTokens(String name, Map<String, List<String>> cache) {
        List<String> cached = cache.get(name);
        if (cached != null) return cached;
        String s = nfkc(name);
        Set<String> raw = new LinkedHashSet<>();
        raw.add(s);
        raw.add(s.replaceAll("\\([^()]*\\)", ""));
        Matcher m = PARENS.matcher(s);
        while (m.find()) raw.add(m.group(1));
        Collections.addAll(raw, ARTIST_SPLIT.split(s));
        List<String> out = new ArrayList<>();
        for (String t : raw) {
            String n = norm(t);
            if (!n.isEmpty() && !out.contains(n)) out.add(n);
        }
        cache.put(name, out);
        return out;
    }

    private static boolean artistMatch(String a, String b, Map<String, List<String>> cache) {
        for (String x : artistTokens(a, cache)) {
            for (String y : artistTokens(b, cache)) {
                if (x.equals(y)) return true;
                String shortS = x.length() <= y.length() ? x : y;
                String longS = x.length() <= y.length() ? y : x;
                if (shortS.length() >= 2 && longS.contains(shortS)) {
                    String extra = longS.replace(shortS, "");
                    if (!containsHan(extra)) return true;
                }
            }
        }
        return false;
    }

    private static boolean artistMatchAny(List<String> names, String singer, Map<String, List<String>> cache) {
        for (String n : names) {
            if (artistMatch(n, singer, cache)) return true;
        }
        return false;
    }

    private static int editDistance(String a, String b) {
        int m = a.length(), n = b.length();
        int[][] d = new int[m + 1][n + 1];
        for (int i = 0; i <= m; i++) d[i][0] = i;
        for (int j = 0; j <= n; j++) d[0][j] = j;
        for (int i = 1; i <= m; i++) {
            for (int j = 1; j <= n; j++) {
                d[i][j] = Math.min(Math.min(d[i - 1][j] + 1, d[i][j - 1] + 1), d[i - 1][j - 1] + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1));
            }
        }
        return d[m][n];
    }

    /** 繁简、平台错别字（如 艾辰/艾晨）归并，仅限同长度的中文艺人名。 */
    private static boolean fuzzySame(String a, String b) {
        String x = norm(a), y = norm(b);
        if (x.isEmpty() || y.isEmpty() || x.length() != y.length()) return false;
        if (x.length() < 2 || x.length() > 6) return false;
        if (!allHan(x) || !allHan(y)) return false;
        return editDistance(x, y) <= (x.length() >= 4 ? 2 : 1);
    }

    private static boolean isGenericSinger(String singer) {
        String n = norm(singer);
        if (n.isEmpty()) return true;
        if (n.contains("群星")) return true;
        return n.equals("华语群星") || n.equals("网络歌手") || n.equals("纯音乐") || n.equals("dj")
                || n.equals("unknown") || n.equals("佚名") || n.equals("未知") || n.equals("variousartists")
                || n.equals("va") || n.equals("伴奏") || n.equals("轻音乐");
    }

    private static double rankWeight(int rank) {
        if (rank == 0) return 20;
        if (rank == 1) return 10;
        if (rank == 2) return 8;
        if (rank == 3) return 6;
        if (rank == 4) return 5;
        if (rank <= 9) return 3;
        if (rank <= 19) return 1;
        return 0.5;
    }

    private static final class Entry {
        final Song song;
        final String src;
        final int rank;
        final String base;
        final String variant;
        final String mention;

        Entry(Song song, String src, int rank) {
            this.song = song;
            this.src = src;
            this.rank = rank;
            this.base = baseTitle(song.name);
            this.variant = classify(song.name);
            this.mention = origMention(song.name);
        }

        boolean explicitCover(Map<String, List<String>> cache) {
            return !mention.isEmpty() && !artistMatch(song.singer, mention, cache);
        }
    }

    private static final class ScoredEntry {
        final Entry entry;
        final double score;

        ScoredEntry(Entry entry, double score) {
            this.entry = entry;
            this.score = score;
        }
    }

    private static final class Group {
        String name;
        final List<String> names = new ArrayList<>();
        final List<Entry> entries = new ArrayList<>();
        final boolean generic;
        double score;
        int platformCount;
        int bestRank = Integer.MAX_VALUE;

        Group(String name) {
            this.name = name;
            this.names.add(name);
            this.generic = isGenericSinger(name);
        }
    }

    /**
     * 给搜索结果打标签，返回识别出的原唱艺人（用于状态栏提示），识别失败返回空串。
     */
    public static String annotate(String query, List<Song> songs) {
        if (songs == null) return "";
        for (Song s : songs) {
            if (s == null) continue;
            s.setBadge("", false);
            s.setOriginalHint("");
        }
        if (query == null || query.trim().isEmpty() || songs.isEmpty()) return "";

        final Map<String, List<String>> cache = new HashMap<>();
        List<Entry> entries = new ArrayList<>();
        Map<String, Integer> sourceCounts = new HashMap<>();
        Set<String> activeSources = new HashSet<>();
        for (Song song : songs) {
            if (song == null) continue;
            String src = song.source == null ? "" : song.source;
            activeSources.add(src);
            Integer c = sourceCounts.get(src);
            int rank = c == null ? 0 : c;
            sourceCounts.put(src, rank + 1);
            entries.add(new Entry(song, src, rank));
        }
        if (entries.isEmpty()) return "";

        Set<String> bases = new HashSet<>();
        for (Entry e : entries) bases.add(e.base);

        String qBase = norm(query);
        String artistHint = "";
        String[] tokens = query.trim().split("\\s+");
        for (String t : tokens) {
            String nt = norm(t);
            if (bases.contains(nt)) {
                qBase = nt;
                StringBuilder sb = new StringBuilder();
                for (String o : tokens) {
                    if (o.equals(t)) continue;
                    if (sb.length() > 0) sb.append(' ');
                    sb.append(o);
                }
                artistHint = sb.toString();
                break;
            }
        }
        if (artistHint.isEmpty() && tokens.length > 1) {
            StringBuilder sb = new StringBuilder();
            for (int i = 1; i < tokens.length; i++) {
                if (sb.length() > 0) sb.append(' ');
                sb.append(tokens[i]);
            }
            artistHint = sb.toString();
        }
        if (!bases.contains(qBase)) {
            for (Entry e : entries) {
                String ak = norm(e.song.singer);
                if (ak.isEmpty() || qBase.equals(ak)) continue;
                if (!qBase.startsWith(ak) && !qBase.endsWith(ak)) continue;
                String rest = qBase.replace(ak, "");
                if (bases.contains(rest)) {
                    qBase = rest;
                    artistHint = e.song.singer;
                    break;
                }
            }
        }

        List<String> mentionArtists = new ArrayList<>();
        for (Entry e : entries) {
            if (!e.base.equals(qBase) || e.mention.isEmpty()) continue;
            if (e.explicitCover(cache) && !mentionArtists.contains(e.mention)) mentionArtists.add(e.mention);
        }

        List<Group> groups = new ArrayList<>();
        for (Entry e : entries) {
            if (!e.base.equals(qBase)) continue;
            String singer = e.song.singer == null ? "" : e.song.singer;
            Group g = null;
            for (Group candidate : groups) {
                if (artistMatchAny(candidate.names, singer, cache)) {
                    g = candidate;
                    break;
                }
            }
            if (g == null) {
                g = new Group(singer);
                groups.add(g);
            }
            g.entries.add(e);
            if (!g.names.contains(singer)) g.names.add(singer);
            if (e.rank < g.bestRank) g.bestRank = e.rank;
        }

        for (int i = 0; i < groups.size(); i++) {
            for (int j = i + 1; j < groups.size(); j++) {
                Group a = groups.get(i), b = groups.get(j);
                if (a.generic || b.generic) continue;
                boolean same = false;
                for (String x : a.names) {
                    for (String y : b.names) {
                        if (fuzzySame(x, y)) {
                            same = true;
                            break;
                        }
                    }
                    if (same) break;
                }
                if (!same) continue;
                a.entries.addAll(b.entries);
                for (String n : b.names) if (!a.names.contains(n)) a.names.add(n);
                if (b.bestRank < a.bestRank) a.bestRank = b.bestRank;
                groups.remove(j);
                j--;
            }
        }

        for (Group g : groups) {
            Map<String, ScoredEntry> byPlat = new HashMap<>();
            double extra = 0;
            int clean = 0, rank0 = 0;
            boolean originalTitle = false;
            for (Entry e : g.entries) {
                boolean cover = e.explicitCover(cache);
                double factor;
                if (cover) factor = 0;
                else if (VARIANT_NONE.equals(e.variant)) factor = 1;
                else if (VARIANT_ALTER.equals(e.variant)) factor = 0.55;
                else if (VARIANT_LIVE.equals(e.variant)) factor = 0.3;
                else factor = 0;
                double sc = rankWeight(e.rank) * factor;
                if (VARIANT_NONE.equals(e.variant) && !cover) clean++;
                if ((VARIANT_NONE.equals(e.variant) || VARIANT_ALTER.equals(e.variant)) && ORIGINAL_TITLE_RE.matcher(e.song.name).find()) {
                    originalTitle = true;
                }
                ScoredEntry prev = byPlat.get(e.src);
                if (prev == null || sc > prev.score) {
                    if (prev != null) extra += Math.min(prev.score, 2) * 0.25;
                    byPlat.put(e.src, new ScoredEntry(e, sc));
                } else {
                    extra += Math.min(sc, 2) * 0.25;
                }
            }
            double score = 0;
            List<Integer> durations = new ArrayList<>();
            for (ScoredEntry se : byPlat.values()) {
                score += se.score;
                if (se.entry.rank == 0 && (VARIANT_NONE.equals(se.entry.variant) || VARIANT_ALTER.equals(se.entry.variant))) rank0++;
                int d = se.entry.song.durationSec();
                if (d > 0) durations.add(d);
            }
            score += Math.min(extra, 4);
            if (rank0 >= 2) score += 8;
            if (byPlat.size() >= 3) score += 3;
            if (clean > 0) score += 4;
            else score -= 5;
            if (originalTitle) score += 6;
            int cluster = 0;
            for (int d : durations) {
                int c = 0;
                for (int d2 : durations) if (Math.abs(d - d2) <= 6) c++;
                if (c > cluster) cluster = c;
            }
            if (cluster >= 3) score += 8;
            else if (cluster >= 2) score += 5;
            for (String m : mentionArtists) {
                if (artistMatchAny(g.names, m, cache)) {
                    score += 6;
                    break;
                }
            }
            if (!artistHint.isEmpty() && artistMatchAny(g.names, artistHint, cache)) score += 20;
            if (g.generic) score -= 30;
            g.score = score;
            g.platformCount = byPlat.size();
        }

        Collections.sort(groups, new Comparator<Group>() {
            @Override
            public int compare(Group a, Group b) {
                if (a.score != b.score) return Double.compare(b.score, a.score);
                if (a.platformCount != b.platformCount) return b.platformCount - a.platformCount;
                return a.bestRank - b.bestRank;
            }
        });

        Group winner = null;
        if (!groups.isEmpty() && groups.get(0).score >= 6) winner = groups.get(0);

        // 原唱基准时长：用于判断“同名、不同艺人、时长一致”的录音室翻唱。
        int winnerDur = 0;
        if (winner != null) {
            List<Integer> ds = new ArrayList<>();
            for (Entry e : winner.entries) {
                int d = e.song.durationSec();
                if (d > 0 && (VARIANT_NONE.equals(e.variant) || VARIANT_ALTER.equals(e.variant))) ds.add(d);
            }
            Collections.sort(ds);
            if (!ds.isEmpty()) winnerDur = ds.get(ds.size() / 2);
        }

        for (Entry e : entries) {
            if (!e.base.equals(qBase)) continue;
            boolean isOriginal = winner != null && artistMatchAny(winner.names, e.song.singer, cache);
            boolean cover = e.explicitCover(cache);
            int d = e.song.durationSec();
            boolean sameSongDuration = winnerDur > 0 && d > 0 && Math.abs(d - winnerDur) <= 10;
            if (isOriginal && !cover && (VARIANT_NONE.equals(e.variant) || VARIANT_ALTER.equals(e.variant))) {
                e.song.setBadge("原唱", true);
            } else if (cover) {
                e.song.setBadge("翻唱", false);
                e.song.setOriginalHint(e.mention);
            } else if (VARIANT_LIVE.equals(e.variant)) {
                e.song.setBadge("现场", false);
            } else if (VARIANT_INST.equals(e.variant)) {
                e.song.setBadge("伴奏", false);
            } else if (VARIANT_REMIX.equals(e.variant)) {
                e.song.setBadge(remixLabel(e.song.name), false);
            } else if (winner != null && !isOriginal && !isGenericSinger(e.song.singer)
                    && (VARIANT_ALTER.equals(e.variant) || sameSongDuration)) {
                e.song.setBadge("翻唱", false);
                e.song.setOriginalHint(winner.name);
            }
        }
        return winner == null ? "" : winner.name;
    }

    private static String remixLabel(String name) {
        String s = nfkc(name);
        if (s.contains("片段")) return "片段";
        if (REMIX_LABEL_RE.matcher(s).find() && !DJ_LABEL_RE.matcher(s).find()) return "Remix";
        return "DJ";
    }
}
