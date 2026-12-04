package net.aifriend;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import java.util.Locale;
import net.aifriend.server.Kind;
import net.aifriend.server.Patterns;
import net.aifriend.server.ServerLog;
import net.aifriend.server.TeleportManager.Dest;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.network.chat.Component;

/** /aifriend tp | server | teach | unmatched — телепорты, настройка под сервер, «доучивание». */
public final class ServerCommands {
    private ServerCommands() {}

    private static void say(CommandContext<FabricClientCommandSource> c, String msg) {
        c.getSource().sendFeedback(Component.literal("[AI Friend] " + msg));
    }

    private static boolean ready(CommandContext<FabricClientCommandSource> c) {
        if (!Bot.INSTANCE.active) {
            say(c, "Бот не активен в этом клиенте (ник клиента ≠ ник из настроек). Команда работает там, где запущен бот.");
            return false;
        }
        return true;
    }

    private static int tp(CommandContext<FabricClientCommandSource> c, String type, String arg) {
        if (!Bot.INSTANCE.active) { // бот в другом окне — пересылаем ему
            com.google.gson.JsonObject o = net.aifriend.link.LinkClient.cmd("tp", arg);
            o.addProperty("type", type);
            net.aifriend.link.LinkClient.send(o).thenAccept(r -> net.minecraft.client.Minecraft.getInstance().execute(() ->
                    say(c, r.has("error") ? r.get("error").getAsString()
                            : r.has("reply") && !r.get("reply").isJsonNull() ? r.get("reply").getAsString() : "отправлено боту: " + type + " " + arg)));
            return 1;
        }
        String why = Bot.INSTANCE.tp.request(Bot.INSTANCE, new Dest(type, arg));
        say(c, why == null ? "Телепорт: " + type + " " + arg : why);
        return 1;
    }

    private static LiteralArgumentBuilder<FabricClientCommandSource> lit(String s) {
        return ClientCommandManager.literal(s);
    }

    public static void register(CommandDispatcher<FabricClientCommandSource> d) {
        d.register(lit("aifriend")
                .then(lit("tp")
                        .then(lit("home").executes(c -> tp(c, "home", ""))
                                .then(ClientCommandManager.argument("name", StringArgumentType.word())
                                        .executes(c -> tp(c, "home", StringArgumentType.getString(c, "name")))))
                        .then(lit("spawn").executes(c -> tp(c, "spawn", "")))
                        .then(lit("back").executes(c -> tp(c, "back", "")))
                        .then(lit("warp").then(ClientCommandManager.argument("name", StringArgumentType.word())
                                .executes(c -> tp(c, "warp", StringArgumentType.getString(c, "name")))))
                        .then(lit("tpa").then(ClientCommandManager.argument("player", StringArgumentType.word())
                                .executes(c -> tp(c, "tpa", StringArgumentType.getString(c, "player")))))
                        .then(lit("yes").executes(c -> {
                            if (!ready(c)) return 0;
                            Bot.INSTANCE.tp.confirmPayment(Bot.INSTANCE);
                            return 1;
                        }))
                        .then(lit("no").executes(c -> {
                            Bot.INSTANCE.tp.cancelPayment();
                            return 1;
                        })))
                .then(lit("server")
                        .then(lit("scan").executes(c -> {
                            if (!ready(c)) return 0;
                            Bot b = Bot.INSTANCE;
                            b.p.connection.sendCommand(b.profile.cmds.get("warps"));
                            b.p.connection.sendCommand(b.profile.cmds.get("homes"));
                            say(c, "Спросил список варпов и домов — запомню ответ.");
                            return 1;
                        }))
                        .then(lit("cmd").then(ClientCommandManager.argument("kind", StringArgumentType.word())
                                .then(ClientCommandManager.argument("template", StringArgumentType.greedyString()).executes(c -> {
                                    if (!ready(c)) return 0;
                                    Bot b = Bot.INSTANCE;
                                    b.profile.cmds.put(StringArgumentType.getString(c, "kind"),
                                            StringArgumentType.getString(c, "template").replaceFirst("^/", ""));
                                    b.profile.unavailable.remove(StringArgumentType.getString(c, "kind"));
                                    b.profile.touch();
                                    say(c, "Команда сохранена для этого сервера.");
                                    return 1;
                                }))))
                        .then(lit("probe")
                                .then(lit("clear").executes(c -> {
                                    if (!ready(c)) return 0;
                                    Bot.INSTANCE.profile.regionProbe.clear();
                                    Bot.INSTANCE.profile.touch();
                                    return 1;
                                }))
                                .then(ClientCommandManager.argument("cmd", StringArgumentType.greedyString()).executes(c -> {
                                    if (!ready(c)) return 0;
                                    Bot.INSTANCE.profile.regionProbe.add(StringArgumentType.getString(c, "cmd").replaceFirst("^/", ""));
                                    Bot.INSTANCE.profile.touch();
                                    say(c, "Буду спрашивать владельца региона этой командой.");
                                    return 1;
                                })))
                        .then(lit("paylimit").then(ClientCommandManager.argument("amount", DoubleArgumentType.doubleArg(0)).executes(c -> {
                            if (!ready(c)) return 0;
                            Bot.INSTANCE.profile.autoPayLimit = DoubleArgumentType.getDouble(c, "amount");
                            Bot.INSTANCE.profile.touch();
                            say(c, "Платные варпы до " + Bot.INSTANCE.profile.autoPayLimit + " оплачиваю без вопросов.");
                            return 1;
                        })))
                        .then(lit("status").executes(c -> {
                            if (!ready(c)) return 0;
                            Bot b = Bot.INSTANCE;
                            say(c, "регион: " + b.region.describe() + (b.region.nearForeign(b) ? "; рядом чужой регион" : ""));
                            say(c, "телепорт: " + b.tp.status(b));
                            say(c, "варпы: " + b.profile.warps + ", дома: " + b.profile.homes);
                            say(c, "кулдауны: " + b.profile.cooldownUntil.keySet().stream()
                                    .filter(k -> b.profile.cooldownLeft(k) > 0)
                                    .map(k -> k + "=" + net.aifriend.server.TeleportManager.human(b.profile.cooldownLeft(k))).toList());
                            say(c, "известные цены: " + b.profile.costs);
                            return 1;
                        })))
                .then(lit("unmatched").executes(c -> {
                    for (String s : ServerLog.recent(8)) say(c, "• " + s);
                    return 1;
                }))
                .then(lit("teach").then(ClientCommandManager.argument("kind", StringArgumentType.word())
                        .executes(c -> teach(c, null))
                        .then(ClientCommandManager.argument("regex", StringArgumentType.greedyString())
                                .executes(c -> teach(c, StringArgumentType.getString(c, "regex")))))));
    }

    /** teach <KIND> — берёт последнюю непонятую строку сервера; teach <KIND> <regex> — свой паттерн. */
    private static int teach(CommandContext<FabricClientCommandSource> c, String regex) {
        Kind k;
        try {
            k = Kind.valueOf(StringArgumentType.getString(c, "kind").toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            say(c, "Типы: " + java.util.Arrays.toString(Kind.values()));
            return 0;
        }
        if (regex == null) {
            String last = ServerLog.last();
            if (last == null) {
                say(c, "Нет нераспознанных строк. Сначала вызови то, что хочешь выучить (например, телепорт).");
                return 0;
            }
            regex = Patterns.generalize(last);
            say(c, "Учу по строке: " + last);
        }
        String err = Patterns.teach(k, regex);
        say(c, err == null ? "Выучил как " + k + ". Числа в строке заменены на (\\d+)." : err);
        return err == null ? 1 : 0;
    }
}
