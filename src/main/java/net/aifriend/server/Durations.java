package net.aifriend.server;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Разбор времени и денег из сообщений: «1 мин 30 сек», «2m 10s», «01:30», «1 234,5». */
public final class Durations {
    private static final Pattern UNIT = Pattern.compile(
            "(\\d+)\\s*(дн\\w*|d(?:ays?)?|час\\w*|ч|h(?:ours?|rs?)?|мин\\w*|m(?:in(?:ute)?s?)?|сек\\w*|с|s(?:ec(?:ond)?s?)?)(?![\\p{L}])",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern CLOCK = Pattern.compile("(?<![\\d:])(\\d{1,2}):(\\d{2})(?![\\d:])");

    private Durations() {}

    /** Секунды из текста или -1, если времени нет. */
    public static long seconds(String text) {
        long total = 0;
        boolean any = false;
        Matcher m = UNIT.matcher(text);
        while (m.find()) {
            long n = Long.parseLong(m.group(1));
            String u = m.group(2).toLowerCase();
            long mul;
            if (u.startsWith("д") || u.startsWith("d")) mul = 86400;
            else if (u.startsWith("ч") || u.startsWith("h")) mul = 3600;
            else if (u.startsWith("м") || u.startsWith("m")) mul = 60;
            else mul = 1;
            total += n * mul;
            any = true;
        }
        if (any) return total;
        Matcher c = CLOCK.matcher(text);
        if (c.find()) return Long.parseLong(c.group(1)) * 60 + Long.parseLong(c.group(2));
        return -1;
    }

    /** Число из строки вида «1 234,50» / «1,234.50» / «100». */
    public static double money(String s) {
        String t = s.replaceAll("[^\\d.,]", "");
        if (t.isEmpty()) return -1;
        int comma = t.lastIndexOf(',');
        int dot = t.lastIndexOf('.');
        if (comma >= 0 && dot >= 0) {
            if (comma > dot) t = t.replace(".", "").replace(',', '.');
            else t = t.replace(",", "");
        } else if (comma >= 0) {
            int after = t.length() - comma - 1;
            t = after <= 2 ? t.replace(',', '.') : t.replace(",", "");
        } else if (dot >= 0) {
            int after = t.length() - dot - 1;
            if (after == 3 && t.indexOf('.') == dot) t = t.replace(".", ""); // «1.234» — тысячи
        }
        try {
            return Double.parseDouble(t);
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
