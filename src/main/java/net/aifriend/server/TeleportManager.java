package net.aifriend.server;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.aifriend.Bot;
import net.aifriend.Config;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Телепорты на серверах: /home, /warp, /spawn, /back, /tpa.
 * Понимает обратный отсчёт («не двигайтесь, через 5 сек»), кулдауны («до следующего телепорта 2 мин»),
 * платные варпы (спрашивает владельца, пока цена не одобрена), отказы и отсутствие команды.
 * Что узнал — запоминает в профиле сервера.
 */
public final class TeleportManager {
    public enum State { IDLE, PRE_BALANCE, SENT, COUNTDOWN, POST_BALANCE }

    public record Dest(String type, String arg) {
        String key() {
            return type;
        }

        String costKey() {
            return type.equals("warp") ? "warp:" + arg.toLowerCase(Locale.ROOT) : type;
        }

        @Override
        public String toString() {
            return arg == null || arg.isBlank() ? type : type + " " + arg;
        }
    }

    private static final java.util.regex.Pattern STRONG_COOLDOWN = java.util.regex.Pattern.compile(
            "(cooldown|кулдаун|повторите|try again|you must wait|next teleport|следующ\\w+\\s+телепорт|до\\s+следующего|осталось)",
            java.util.regex.Pattern.CASE_INSENSITIVE | java.util.regex.Pattern.UNICODE_CASE);

    private State state = State.IDLE;
    private Dest dest;
    private long sentTick;
    private long sendAt;
    private long countdownUntil;
    private long postUntil;
    private Vec3 lastPos = Vec3.ZERO;
    private ResourceKey<Level> startDim;
    private double balanceBefore = -1;
    private double lastBalance = -1;
    private Dest pending;
    private long pendingUntil;

    public State state() {
        return state;
    }

    public Dest current() {
        return dest;
    }

    public Dest pendingPayment() {
        return pending;
    }

    /** Во время отсчёта нельзя двигаться — бот замирает и ничего не делает. */
    public boolean freeze(Bot b) {
        return state == State.COUNTDOWN || (state == State.SENT && b.tick - sentTick < 60);
    }

    public String status(Bot b) {
        return switch (state) {
            case IDLE -> pending != null ? "жду разрешения оплатить: " + pending : "ничего";
            case PRE_BALANCE, SENT -> "отправил " + dest;
            case COUNTDOWN -> "жду телепорт (" + Math.max(0, (countdownUntil - b.tick) / 20) + " с): " + dest;
            case POST_BALANCE -> "проверяю баланс после " + dest;
        };
    }

    // ---------- запрос ----------

    /** Запускает телепорт. Возвращает null, если пошло; иначе причину отказа. */
    public String request(Bot b, Dest d) {
        return request(b, d, false);
    }

    public String request(Bot b, Dest d, boolean confirmed) {
        if (state != State.IDLE) return "занят телепортом: " + dest;
        ServerProfile prof = b.profile;
        if (prof.unavailable.contains(d.type())) {
            say(b, "tp_denied", Map.of());
            return "на этом сервере команда «" + d.type() + "» недоступна";
        }
        long left = prof.cooldownLeft(d.key());
        if (left > 0) {
            say(b, "tp_cooldown", Map.of("t", human(left)));
            return "кулдаун ещё " + human(left);
        }
        if (prof.cooldownLeft("nomoney:" + d.costKey()) > 0) {
            say(b, "tp_nomoney", Map.of());
            return "денег не хватало недавно";
        }
        if (d.type().equals("warp")) {
            Double known = prof.costs.get(d.costKey());
            boolean needAsk = known == null || known > prof.autoPayLimit;
            if (needAsk && !confirmed && !(known != null && known <= 0)) {
                pending = d;
                pendingUntil = b.tick + 20 * 60;
                say(b, "tp_ask_pay", Map.of("dest", d.toString(), "cost", known == null ? "?" : fmt(known)));
                return "нужно разрешение владельца: " + (known == null ? "цена неизвестна" : "цена " + fmt(known));
            }
        }
        pending = null;
        dest = d;
        startDim = b.level.dimension();
        lastPos = b.p.position();
        balanceBefore = -1;
        if (d.type().equals("warp") && prof.cmds.containsKey("balance")) {
            b.p.connection.sendCommand(prof.cmds.get("balance"));
            state = State.PRE_BALANCE;
            sendAt = b.tick + 15;
        } else {
            send(b);
        }
        return null;
    }

    private void send(Bot b) {
        String tpl = b.profile.cmds.get(dest.type());
        if (tpl == null) {
            fail(b, "tp_denied", Map.of());
            return;
        }
        String arg = dest.arg() == null ? "" : dest.arg();
        if (arg.isBlank() && dest.type().equals("home")) arg = "home";
        String cmd = tpl.replace("{name}", arg).replace("{player}", arg).trim();
        b.p.connection.sendCommand(cmd);
        state = State.SENT;
        sentTick = b.tick;
        say(b, "tp_start", Map.of("dest", dest.toString()));
    }

    public void confirmPayment(Bot b) {
        if (pending == null) return;
        Dest d = pending;
        pending = null;
        request(b, d, true);
    }

    public void cancelPayment() {
        pending = null;
    }

    // ---------- сообщения сервера ----------

    public void onMessage(Bot b, List<Patterns.Hit> hits, String text) {
        for (Patterns.Hit h : hits) {
            switch (h.kind()) {
                case TPA_REQUEST -> incomingTpa(b, h.m().group(1));
                case BALANCE -> {
                    double v = Durations.money(h.m().group(1));
                    if (v >= 0) {
                        lastBalance = v;
                        if (state == State.PRE_BALANCE) balanceBefore = v;
                    }
                }
                case WARP_LIST -> learnList(b.profile.warps, h.m().group(1), b);
                case HOME_LIST -> learnList(b.profile.homes, h.m().group(1), b);
                default -> {
                }
            }
        }
        if (state == State.IDLE || state == State.PRE_BALANCE || state == State.POST_BALANCE) return;

        boolean countdown = false;
        boolean strongCooldown = STRONG_COOLDOWN.matcher(text).find(); // «повторите через 30 секунд» — это кулдаун, а не отсчёт
        for (Patterns.Hit h : hits) {
            if (strongCooldown && (h.kind() == Kind.COUNTDOWN || h.kind() == Kind.DONT_MOVE)) continue;
            switch (h.kind()) {
                case COUNTDOWN -> {
                    countdown = true;
                    long secs = h.m().groupCount() >= 1 && h.m().group(1) != null ? Long.parseLong(h.m().group(1)) : 5;
                    startCountdown(b, secs);
                }
                case DONT_MOVE -> {
                    if (state == State.SENT) startCountdown(b, 5);
                    countdown = true;
                }
                case COST -> {
                    double amount = Durations.money(h.m().group(1));
                    if (amount >= 0) {
                        b.profile.costs.put(dest.costKey(), amount);
                        b.profile.touch();
                    }
                }
                default -> {
                }
            }
        }
        for (Patterns.Hit h : hits) {
            switch (h.kind()) {
                case COOLDOWN -> {
                    long secs = Durations.seconds(text);
                    if (secs > 0 && !countdown) {
                        b.profile.setCooldown(dest.key(), secs);
                        fail(b, "tp_cooldown", Map.of("t", human(secs)));
                        return;
                    }
                }
                case NO_MONEY -> {
                    b.profile.setCooldown("nomoney:" + dest.costKey(), 600);
                    fail(b, "tp_nomoney", Map.of());
                    return;
                }
                case CANCELLED -> {
                    fail(b, "tp_denied", Map.of());
                    return;
                }
                case UNKNOWN_COMMAND, NO_PERMISSION -> {
                    b.profile.unavailable.add(dest.type());
                    b.profile.touch();
                    fail(b, "tp_denied", Map.of());
                    return;
                }
                case NO_HOME, NO_WARP -> {
                    fail(b, "tp_denied", Map.of());
                    return;
                }
                case SUCCESS -> {
                    if (!countdown) {
                        success(b);
                        return;
                    }
                }
                default -> {
                }
            }
        }
    }

    private void startCountdown(Bot b, long secs) {
        state = State.COUNTDOWN;
        countdownUntil = b.tick + secs * 20;
        say(b, "tp_wait", Map.of("t", String.valueOf(secs)));
    }

    private void incomingTpa(Bot b, String who) {
        String boss = Config.get().ownerName;
        if (!boss.isBlank() && boss.equalsIgnoreCase(who)) {
            b.p.connection.sendCommand(b.profile.cmds.get("tpaccept"));
            say(b, "tp_accept", Map.of("who", who));
        } else {
            b.p.connection.sendCommand(b.profile.cmds.get("tpdeny"));
        }
    }

    private static void learnList(List<String> into, String raw, Bot b) {
        List<String> names = new ArrayList<>();
        for (String part : raw.split("[,;]+")) {
            String n = part.replaceAll("[^\\p{L}\\p{N}_\\-]", "").trim();
            if (n.length() >= 1 && n.length() <= 32) names.add(n);
        }
        if (!names.isEmpty()) {
            into.clear();
            into.addAll(names);
            b.profile.touch();
        }
    }

    // ---------- тик ----------

    public void tick(Bot b) {
        if (pending != null && b.tick > pendingUntil) pending = null;
        Vec3 pos = b.p.position();
        if (state == State.SENT || state == State.COUNTDOWN) {
            boolean jumped = pos.distanceTo(lastPos) > 6 || b.level.dimension() != startDim;
            if (jumped) success(b);
        }
        lastPos = pos;
        switch (state) {
            case PRE_BALANCE -> {
                if (b.tick >= sendAt) send(b);
            }
            case SENT -> {
                if (b.tick - sentTick > 140) fail(b, "tp_denied", Map.of()); // сервер молчит
            }
            case COUNTDOWN -> {
                if (b.tick > countdownUntil + 100) fail(b, "tp_denied", Map.of());
            }
            case POST_BALANCE -> {
                if (b.tick >= postUntil) state = State.IDLE;
            }
            default -> {
            }
        }
    }

    private void success(Bot b) {
        say(b, "tp_done", Map.of("dest", String.valueOf(dest)));
        b.walker.cancel();
        if (dest != null && dest.type().equals("warp") && balanceBefore >= 0 && b.profile.cmds.containsKey("balance")) {
            double before = balanceBefore;
            b.p.connection.sendCommand(b.profile.cmds.get("balance"));
            state = State.POST_BALANCE;
            postUntil = b.tick + 40;
            // цену узнаём по разнице баланса, когда придёт ответ
            final Dest d = dest;
            pendingCostCheck = () -> {
                if (lastBalance >= 0 && before > lastBalance) {
                    b.profile.costs.put(d.costKey(), before - lastBalance);
                    b.profile.touch();
                }
            };
        } else {
            state = State.IDLE;
        }
    }

    private Runnable pendingCostCheck;

    /** Вызывается из Bot после ответа на баланс. */
    public void afterBalance() {
        if (pendingCostCheck != null) {
            pendingCostCheck.run();
            pendingCostCheck = null;
        }
    }

    private void fail(Bot b, String line, Map<String, String> vars) {
        state = State.IDLE;
        say(b, line, vars);
    }

    private static void say(Bot b, String key, Map<String, String> vars) {
        b.talker.say(b, key, true, 100, vars);
    }

    public static String human(long secs) {
        if (secs >= 3600) return (secs / 3600) + " ч " + ((secs % 3600) / 60) + " мин";
        if (secs >= 60) return (secs / 60) + " мин " + (secs % 60) + " с";
        return secs + " с";
    }

    private static String fmt(double v) {
        return v == Math.floor(v) ? String.valueOf((long) v) : String.format(Locale.ROOT, "%.2f", v);
    }

    public void reset() {
        state = State.IDLE;
        dest = null;
        pending = null;
        pendingCostCheck = null;
    }
}
