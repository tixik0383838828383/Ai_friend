package net.aifriend.server;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.aifriend.Bot;
import net.aifriend.Config;
import net.minecraft.core.BlockPos;

/**
 * Где сейчас бот: в своём регионе, в регионе владельца, в чужом или вне регионов, и есть ли чужой регион рядом.
 * Источники: сообщения/титры/экшн-бар при входе и выходе, отказы «нельзя строить», необязательная команда-проба
 * вроде «rg info», и память по ячейкам 8x8 блоков, которая пополняется по ходу игры (так бот «доучивается» карте).
 */
public final class RegionTracker {
    public enum Relation { NONE, OWN, OWNER, FOREIGN, UNKNOWN }

    private static final Pattern OWNERS = Pattern.compile(
            "(?:owners?|владельц\\w*|владелец|хозя\\w+)\\s*[:\\-]\\s*(.+)", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern MEMBERS = Pattern.compile(
            "(?:members?|участник\\w*|жител\\w+|trusted|доверенн\\w+)\\s*[:\\-]\\s*(.+)", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern POSSESSIVE = Pattern.compile(
            "(?:(\\w{3,16})(?:'s|’s)|(?:игрока|player|владелец|owner|принадлежит)\\s*:?\\s*(\\w{3,16}))", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private Relation current = Relation.NONE;
    private String name = "";
    private long deniedTick = -10000;
    private long probeTick = -10000;
    private long lastMark = -100;
    private Relation lastAnnounced = Relation.NONE;

    public Relation relation() {
        return current;
    }

    public String regionName() {
        return name;
    }

    public boolean inForeign() {
        return current == Relation.FOREIGN;
    }

    /** Можно ли здесь ломать и строить. */
    public boolean canModify() {
        return current != Relation.FOREIGN;
    }

    public long ticksSinceDenied(Bot b) {
        return b.tick - deniedTick;
    }

    // ---------- память по ячейкам ----------

    private static String cellKey(Bot b, BlockPos pos) {
        return b.level.dimension().location() + "|" + (pos.getX() >> 3) + "|" + (pos.getZ() >> 3);
    }

    private void mark(Bot b, BlockPos pos, Relation r, String regionName) {
        String k = cellKey(b, pos);
        if (r == Relation.NONE) b.profile.cells.remove(k);
        else b.profile.cells.put(k, r.name() + "|" + regionName);
        b.profile.touch();
    }

    private Relation recalled(Bot b, BlockPos pos) {
        String v = b.profile.cells.get(cellKey(b, pos));
        if (v == null) return Relation.NONE;
        try {
            return Relation.valueOf(v.split("\\|", 2)[0]);
        } catch (IllegalArgumentException e) {
            return Relation.NONE;
        }
    }

    /** Этот блок в ячейке, которая известна как чужая/защищённая. */
    public boolean isProtectedBlock(Bot b, BlockPos pos) {
        return recalled(b, pos) == Relation.FOREIGN;
    }

    /** Рядом (в соседних ячейках, примерно до 16 блоков) есть чужой регион. */
    public boolean nearForeign(Bot b) {
        BlockPos p = b.p.blockPosition();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (recalled(b, p.offset(dx * 8, 0, dz * 8)) == Relation.FOREIGN) return true;
            }
        }
        return false;
    }

    // ---------- сообщения ----------

    private Relation ownerOf(Bot b, String who) {
        String self = b.mc.getUser().getName();
        if (who.equalsIgnoreCase(self)) return Relation.OWN;
        String boss = Config.get().ownerName;
        if (!boss.isBlank() && who.equalsIgnoreCase(boss)) return Relation.OWNER;
        return Relation.FOREIGN;
    }

    private Relation resolve(Bot b, String text, List<String> names) {
        Relation best = Relation.UNKNOWN;
        for (String n : names) {
            Relation r = ownerOf(b, n);
            if (r == Relation.OWN) return Relation.OWN;
            if (r == Relation.OWNER) best = Relation.OWNER;
            else if (best == Relation.UNKNOWN) best = Relation.FOREIGN;
        }
        return best;
    }

    public void onMessage(Bot b, List<Patterns.Hit> hits, String text) {
        BlockPos pos = b.p.blockPosition();

        // ответ на пробную команду: владельцы и участники
        if (b.tick - probeTick < 80) {
            Matcher om = OWNERS.matcher(text);
            if (om.find()) {
                List<String> names = split(om.group(1));
                Relation r = resolve(b, text, names);
                Matcher mm = MEMBERS.matcher(text);
                if (r == Relation.FOREIGN && mm.find()) {
                    for (String n : split(mm.group(1))) {
                        if (n.equalsIgnoreCase(b.mc.getUser().getName())) r = Relation.OWN; // бот участник региона
                    }
                }
                set(b, r, names.isEmpty() ? name : names.get(0));
                return;
            }
        }

        boolean entered = false;
        for (Patterns.Hit h : hits) {
            if (h.kind() == Kind.REGION_ENTER) entered = true;
        }
        for (Patterns.Hit h : hits) {
            switch (h.kind()) {
                case REGION_ENTER -> {
                    String region = h.m().groupCount() >= 1 && h.m().group(1) != null ? h.m().group(1).trim() : "";
                    Relation r = guess(b, text);
                    set(b, r, region);
                }
                case REGION_LEAVE -> {
                    set(b, Relation.NONE, "");
                    mark(b, pos, Relation.NONE, "");
                }
                case PROTECTED -> {
                    if (entered) break; // «вы вошли в приват игрока X» — это не отказ
                    deniedTick = b.tick;
                    set(b, Relation.FOREIGN, name.isEmpty() ? "защищено" : name);
                    mark(b, pos, Relation.FOREIGN, name);
                }
                default -> {
                }
            }
        }
    }

    private Relation guess(Bot b, String text) {
        String self = b.mc.getUser().getName();
        String boss = Config.get().ownerName;
        String low = text.toLowerCase(Locale.ROOT);
        if (low.contains(self.toLowerCase(Locale.ROOT))) return Relation.OWN;
        if (!boss.isBlank() && low.contains(boss.toLowerCase(Locale.ROOT))) return Relation.OWNER;
        Matcher m = POSSESSIVE.matcher(text);
        if (m.find()) {
            String who = m.group(1) != null ? m.group(1) : m.group(2);
            return ownerOf(b, who);
        }
        return Relation.UNKNOWN; // регион есть, чей — непонятно; спросим пробной командой
    }

    private static List<String> split(String s) {
        List<String> out = new java.util.ArrayList<>();
        for (String part : s.split("[,;\\s]+")) {
            String n = part.replaceAll("^[a-z]:", "").replaceAll("[^\\w]", "");
            if (n.length() >= 3 && n.length() <= 16) out.add(n);
        }
        return out;
    }

    private void set(Bot b, Relation r, String region) {
        current = r;
        name = region;
        if (r != Relation.NONE && r != Relation.UNKNOWN) mark(b, b.p.blockPosition(), r, region);
        if (r != lastAnnounced) {
            lastAnnounced = r;
            switch (r) {
                case FOREIGN -> b.talker.say(b, "region_foreign", false, 1200, java.util.Map.of("region", region.isEmpty() ? "тут" : region));
                case OWN -> b.talker.say(b, "region_own", false, 1200);
                case OWNER -> b.talker.say(b, "region_owner", false, 1200);
                default -> {
                }
            }
        }
    }

    // ---------- тик ----------

    public void tick(Bot b) {
        // по ходу пути пополняем карту: пока мы внутри региона, ячейки под ногами тоже его
        if (b.tick - lastMark >= 20) {
            lastMark = b.tick;
            if (current == Relation.FOREIGN || current == Relation.OWN || current == Relation.OWNER) {
                mark(b, b.p.blockPosition(), current, name);
            } else if (current == Relation.NONE && recalled(b, b.p.blockPosition()) == Relation.FOREIGN) {
                // вернулись в известную чужую ячейку без сообщения
                current = Relation.FOREIGN;
                name = "известная территория";
            }
        }
        // регион есть, а чей — не знаем: спрашиваем сервер, если пользователь настроил команду
        if (current == Relation.UNKNOWN && !b.profile.regionProbe.isEmpty() && b.tick - probeTick > 600) {
            probeTick = b.tick;
            b.p.connection.sendCommand(b.profile.regionProbe.get(0));
        }
        b.profile.flush(b.tick, false);
    }

    public void reset() {
        current = Relation.NONE;
        name = "";
        lastAnnounced = Relation.NONE;
    }

    public String describe() {
        return switch (current) {
            case NONE -> "вне регионов";
            case OWN -> "в своём регионе " + name;
            case OWNER -> "в регионе владельца " + name;
            case FOREIGN -> "в чужом регионе " + name;
            case UNKNOWN -> "в регионе " + name + " (чей — неизвестно)";
        };
    }
}
