package net.aifriend;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.aifriend.server.TeleportManager.Dest;
import net.minecraft.network.chat.Component;

/** Приказы владельца обычными словами в чате: телепорты, оплата. Остальные приказы разбирает Bot.onChat. */
public final class Orders {
    private static final int F = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
    private static final Pattern YES = Pattern.compile("(?<![\\p{L}])(да|ага|ок|окей|давай|плати|yes|ok|okay|sure|pay)(?![\\p{L}])", F);
    private static final Pattern NO = Pattern.compile("(?<![\\p{L}])(нет|не надо|отмена|отмени|no|cancel)(?![\\p{L}])", F);
    private static final Pattern WARP = Pattern.compile("(?:варп|warp)\\s+(\\S+)", F);
    private static final Pattern HOME = Pattern.compile("(?:домой|(?<![\\p{L}])home(?![\\p{L}]))(?:\\s+(\\S+))?", F);
    private static final Pattern SPAWN = Pattern.compile("(?<![\\p{L}])(?:спавн|spawn)(?![\\p{L}])", F);
    private static final Pattern TO_ME = Pattern.compile("(?:ко мне|телепортируйся ко мне|tpa|tp me)", F);

    private Orders() {}

    public static void reply(Bot b, String text) {
        b.mc.gui.getChat().addMessage(Component.literal("[AI Friend] " + text));
    }

    /** true — приказ распознан и выполнен/отклонён. */
    public static boolean handle(Bot b, String sender, String text) {
        String t = text.toLowerCase(Locale.ROOT).trim();
        if (b.tp.pendingPayment() != null) {
            if (YES.matcher(t).find()) {
                b.tp.confirmPayment(b);
                return true;
            }
            if (NO.matcher(t).find()) {
                b.tp.cancelPayment();
                return true;
            }
        }
        Matcher m = WARP.matcher(t);
        if (m.find()) return run(b, new Dest("warp", m.group(1)));
        m = HOME.matcher(t);
        if (m.find()) return run(b, new Dest("home", m.group(1) == null ? "" : m.group(1)));
        if (SPAWN.matcher(t).find()) return run(b, new Dest("spawn", ""));
        if (TO_ME.matcher(t).find()) return run(b, new Dest("tpa", sender));
        return false;
    }

    private static boolean run(Bot b, Dest d) {
        String why = b.tp.request(b, d);
        if (why != null) reply(b, why);
        return true;
    }
}
