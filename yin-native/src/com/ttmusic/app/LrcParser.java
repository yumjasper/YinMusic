package com.ttmusic.app;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class LrcParser {
    public static class Line {
        public final int timeMs;
        public final String text;

        public Line(int timeMs, String text) {
            this.timeMs = timeMs;
            this.text = text;
        }
    }

    private static final Pattern TS = Pattern.compile("\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?\\]");

    private LrcParser() {
    }

    public static List<Line> parse(String lrc) {
        List<Line> out = new ArrayList<>();
        if (lrc == null || lrc.trim().isEmpty()) return out;
        String[] rows = lrc.replace("\r", "").split("\n");
        for (String row : rows) {
            Matcher m = TS.matcher(row);
            List<Integer> times = new ArrayList<>();
            int end = 0;
            while (m.find()) {
                try {
                    int min = Integer.parseInt(m.group(1));
                    int sec = Integer.parseInt(m.group(2));
                    String frac = m.group(3);
                    int ms = 0;
                    if (frac != null) {
                        if (frac.length() == 1) ms = Integer.parseInt(frac) * 100;
                        else if (frac.length() == 2) ms = Integer.parseInt(frac) * 10;
                        else ms = Integer.parseInt(frac.substring(0, 3));
                    }
                    times.add(((min * 60 + sec) * 1000) + ms);
                    end = m.end();
                } catch (Throwable ignored) {
                }
            }
            if (times.isEmpty()) continue;
            String text = row.substring(end).trim();
            if (text.isEmpty()) continue;
            for (int t : times) out.add(new Line(t, text));
        }
        Collections.sort(out, new Comparator<Line>() {
            @Override
            public int compare(Line a, Line b) {
                return Integer.compare(a.timeMs, b.timeMs);
            }
        });
        return out;
    }
}
