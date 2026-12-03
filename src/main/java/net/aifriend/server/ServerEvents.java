package net.aifriend.server;

import java.util.List;
import net.aifriend.Bot;

/** Вход для всех текстов от сервера: чат, системные сообщения, экшн-бар, титры. */
public final class ServerEvents {
    private ServerEvents() {}

    public static void onMessage(String raw, boolean fromPlayer) {
        Bot b = Bot.INSTANCE;
        if (!b.active || b.p == null || b.level == null || b.profile == null || raw == null) return;
        String text = raw.replaceAll("§.", "").trim();
        if (text.isEmpty()) return;
        List<Patterns.Hit> hits = Patterns.classify(text);
        b.region.onMessage(b, hits, text);
        b.tp.onMessage(b, hits, text);
        if (hits.stream().anyMatch(h -> h.kind() == Kind.BALANCE)) b.tp.afterBalance();
        if (hits.isEmpty() && !fromPlayer && !text.startsWith("<")) ServerLog.add(text);
    }
}
