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
        if (cmd.equals("cfg")) { // настройка бота из клиента хозяина
            applyCfg(req.has("arg") ? req.get("arg").getAsString() : "");
            if (!b.active) {
                out.addProperty("active", false);
                out.addProperty("name", Config.get().playerName);
                return out;
            }
            return status(b);
        }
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
            case "addhome" -> addName(b.profile.homes, arg, b);
            case "addwarp" -> addName(b.profile.warps, arg, b);
            case "delhome" -> {
                b.profile.homes.remove(arg);
                b.profile.touch();
            }
            case "delwarp" -> {
                b.profile.warps.remove(arg);
                b.profile.touch();
            }
            case "pause" -> b.paused = !b.paused;
            case "forget" -> b.region.forgetAll(b);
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

    private static void addName(java.util.List<String> list, String name, Bot b) {
        String n = name.trim();
        if (n.isEmpty() || n.contains(" ") || list.contains(n)) return;
        list.add(n);
        b.profile.touch();
    }

    /** arg: "ключ=значение;ключ=значение" — character, owner, role, speak, scaffold, tunnel, enabled. */
    private static void applyCfg(String arg) {
        Config c = Config.get();
        for (String kv : arg.split(";")) {
            int i = kv.indexOf('=');
            if (i < 1) continue;
            String k = kv.substring(0, i).trim();
            String v = kv.substring(i + 1).trim();
            switch (k) {
                case "character" -> c.character = v;
                case "owner" -> c.ownerName = v;
                case "role" -> c.role = v;
                case "speak" -> {
                    c.speakMode = v;
                    c.speakInChat = !v.equals("local");
                }
                case "scaffold" -> c.scaffold = v.equals("1");
                case "tunnel" -> c.tunnel = v.equals("1");
                case "enabled" -> c.enabled = v.equals("1");
                case "name" -> c.playerName = v;
                default -> {
                }
            }
        }
        Config.save();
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
        JsonArray nts = new JsonArray();
        b.notes.forEach(nts::add);
        o.add("notes", nts);
        o.addProperty("paused", b.paused);
        o.addProperty("yield", b.yielding());
        o.addProperty("character", Config.get().character);
        o.addProperty("owner", Config.get().ownerName);
        o.addProperty("speak", Config.get().speakMode);
        o.addProperty("scaffold", Config.get().scaffold);
        o.addProperty("tunnel", Config.get().tunnel);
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
