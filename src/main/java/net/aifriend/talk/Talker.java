package net.aifriend.talk;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import net.aifriend.Bot;
import net.aifriend.Config;
import net.aifriend.persona.Persona;
import net.minecraft.network.chat.Component;

/** Выбирает и произносит реплики по ключу события с учётом характера, условий и кулдаунов. */
public final class Talker {
    private record Pending(long at, String text) {}

    private final LineBank bank = new LineBank();
    private final Random rnd = new Random();
    private final Map<String, Long> cooldowns = new HashMap<>();
    private final Deque<String> recent = new ArrayDeque<>();
    private final List<Pending> queue = new ArrayList<>();
    private long lastSpoke = -1000;
    /** Последние реплики — показываются в окне управления. */
    public final Deque<String> history = new ArrayDeque<>();

    /** Сказать реплику по ключу события. force=true — игнорировать болтливость характера. */
    public boolean say(Bot b, String key, boolean force) {
        return say(b, key, force, 600);
    }

    public boolean say(Bot b, String key, boolean force, int cooldownTicks) {
        return say(b, key, force, cooldownTicks, Map.of());
    }

    /** Реплика с подстановками {t}, {cost}, {dest}, {who}, {region}. */
    public boolean say(Bot b, String key, boolean force, int cooldownTicks, Map<String, String> vars) {
        Persona persona = b.persona;
        long now = b.tick;
        if (!force && rnd.nextDouble() > persona.chatter()) return false;
        Long until = cooldowns.get(key);
        if (until != null && now < until) return false;
        if (now - lastSpoke < 40) return false;

        Set<String> flags = b.flags();
        List<LineBank.Line> ok = new ArrayList<>();
        for (LineBank.Line l : bank.pool(persona, key)) {
            if (flags.containsAll(l.conds()) && vars.keySet().containsAll(l.vars())) ok.add(l);
        }
        if (ok.isEmpty()) return false;
        LineBank.Line pick = null;
        for (int tries = 0; tries < 6; tries++) {
            LineBank.Line c = ok.get(rnd.nextInt(ok.size()));
            String id = c.segs().get(0).text();
            if (!recent.contains(id)) {
                pick = c;
                break;
            }
        }
        if (pick == null) pick = ok.get(rnd.nextInt(ok.size()));
        recent.addLast(pick.segs().get(0).text());
        while (recent.size() > 12) recent.removeFirst();

        long at = now;
        for (LineBank.Seg s : pick.segs()) {
            at += s.delayTicks();
            String txt = s.text();
            for (Map.Entry<String, String> e : vars.entrySet()) txt = txt.replace("{" + e.getKey() + "}", e.getValue());
            queue.add(new Pending(at, txt));
        }
        cooldowns.put(key, now + cooldownTicks);
        lastSpoke = now;
        return true;
    }

    public void tick(Bot b) {
        if (queue.isEmpty()) return;
        List<Pending> due = new ArrayList<>();
        for (Pending p : queue) {
            if (p.at() <= b.tick) due.add(p);
        }
        queue.removeAll(due);
        for (Pending p : due) output(b, p.text());
    }

    private void output(Bot b, String text) {
        history.addLast(text);
        while (history.size() > 8) history.removeFirst();
        String mode = Config.get().speakMode == null ? "local" : Config.get().speakMode;
        String boss = Config.get().ownerName;
        if (mode.equals("whisper") && !text.startsWith("/")) {
            if (boss.isBlank()) {
                net.minecraft.client.player.AbstractClientPlayer o = b.owner();
                if (o != null) boss = o.getName().getString();
            }
            String cmd = b.profile.cmds.getOrDefault("msg", "msg");
            if (!boss.isBlank()) b.p.connection.sendCommand(cmd + " " + boss + " " + text);
            else b.mc.gui.getChat().addMessage(Component.literal("<" + b.mc.getUser().getName() + "> " + text));
        } else if (mode.equals("chat") && !text.startsWith("/")) {
            b.p.connection.sendChat(text);
        } else {
            b.mc.gui.getChat().addMessage(Component.literal("<" + b.mc.getUser().getName() + "> " + text));
        }
    }

    public void reset() {
        queue.clear();
        cooldowns.clear();
        recent.clear();
        bank.clear();
    }
}
