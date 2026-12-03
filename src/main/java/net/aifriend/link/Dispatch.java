package net.aifriend.link;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.aifriend.Bot;
import net.aifriend.Config;
import net.aifriend.Order;
import net.aifriend.server.TeleportManager.Dest;
import net.aifriend.task.MineKind;

/** Выполняет приказы из окна управления (в главном потоке игры) и собирает статус. */
public final class Dispatch {
    private Dispatch() {}

    public static JsonObject run(JsonObject req) {
        String cmd = req.has("cmd") ? req.get("cmd").getAsString() : "status";
        Bot b = Bot.INSTANCE;
        JsonObject out = new JsonObject();
        if (!b.active) {
            out.addProperty("active", false);
            out.addProperty("name", Config.get().playerName);
            return out;
        }
        String arg = req.has("arg") ? req.get("arg").getAsString() : "";
        String reply = null;
        switch (cmd) {
            case "follow" -> b.setOrder(Order.FOLLOW);
            case "stay" -> b.setOrder(Order.STAY);
            case "wood" -> {
                b.woodTarget = parseInt(arg, 16);
                b.setOrder(Order.WOOD);
            }
            case "tools" -> b.setOrder(Order.TOOLS);
            case "smelt" -> b.setOrder(Order.SMELT);
            case "build" -> b.setOrder(Order.BUILD);
            case "mine" -> {
                b.mineKind = MineKind.parse(arg.toLowerCase());
                b.mineCount = b.mineKind == MineKind.STONE ? 32 : 8;
                b.setOrder(Order.MINE);
            }
            case "say" -> b.command(owner(b), arg);
            case "tp" -> {
                String type = req.has("type") ? req.get("type").getAsString() : "home";
                reply = b.tp.request(b, new Dest(type, arg));
            }
            case "pay" -> {
                if (arg.equals("yes")) b.tp.confirmPayment(b);
                else b.tp.cancelPayment();
            }
            case "scan" -> {
                b.p.connection.sendCommand(b.profile.cmds.get("warps"));
                b.p.connection.sendCommand(b.profile.cmds.get("homes"));
            }
            default -> {
            }
        }
        JsonObject s = status(b);
        if (reply != null) s.addProperty("reply", reply);
        return s;
    }

    private static String owner(Bot b) {
        String o = Config.get().ownerName;
        return o.isBlank() ? "owner" : o;
    }

    private static int parseInt(String s, int def) {
        try {
            return Math.max(1, Integer.parseInt(s.trim()));
        } catch (Exception e) {
            return def;
        }
    }

    public static JsonObject status(Bot b) {
        JsonObject o = new JsonObject();
        o.addProperty("active", true);
        o.addProperty("name", b.mc.getUser().getName());
        o.addProperty("persona", b.persona.title());
        o.addProperty("order", b.order.name());
        o.addProperty("task", b.taskName());
        o.addProperty("hp", (int) b.p.getHealth());
        o.addProperty("food", b.p.getFoodData().getFoodLevel());
        o.addProperty("pos", b.p.blockPosition().toShortString());
        o.addProperty("region", b.region.describe());
        o.addProperty("near", b.region.nearForeign(b));
        o.addProperty("tp", b.tp.status(b));
        o.addProperty("pending", b.tp.pendingPayment() == null ? "" : b.tp.pendingPayment().toString());
        JsonArray warps = new JsonArray();
        b.profile.warps.forEach(warps::add);
        o.add("warps", warps);
        JsonArray homes = new JsonArray();
        b.profile.homes.forEach(homes::add);
        o.add("homes", homes);
        JsonObject cds = new JsonObject();
        for (String k : b.profile.cooldownUntil.keySet()) {
            long left = b.profile.cooldownLeft(k);
            if (left > 0) cds.addProperty(k, left);
        }
        o.add("cooldowns", cds);
        JsonArray log = new JsonArray();
        b.talker.history.forEach(log::add);
        o.add("log", log);
        return o;
    }
}
