package net.aifriend;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.aifriend.persona.Persona;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.network.chat.Component;

/** /aifriend — настройка прямо в игре. */
public final class Commands {
    private Commands() {}

    private static void say(FabricClientCommandSource s, String msg) {
        s.sendFeedback(Component.literal("[AI Friend] " + msg));
    }

    public static void register(CommandDispatcher<FabricClientCommandSource> d) {
        d.register(ClientCommandManager.literal("aifriend")
                .then(ClientCommandManager.literal("name")
                        .then(ClientCommandManager.argument("nick", StringArgumentType.word()).executes(c -> {
                            Config.get().playerName = StringArgumentType.getString(c, "nick");
                            Config.save();
                            say(c.getSource(), "Бот играет за ник: " + Config.get().playerName);
                            return 1;
                        })))
                .then(ClientCommandManager.literal("character")
                        .then(ClientCommandManager.argument("id", StringArgumentType.word()).executes(c -> {
                            Persona p = Persona.byId(StringArgumentType.getString(c, "id"));
                            Config.get().character = p.id();
                            Config.save();
                            say(c.getSource(), "Характер: " + p.title() + " (borya / player / claude)");
                            return 1;
                        })))
                .then(ClientCommandManager.literal("owner")
                        .then(ClientCommandManager.argument("nick", StringArgumentType.word()).executes(c -> {
                            Config.get().ownerName = StringArgumentType.getString(c, "nick");
                            Config.save();
                            say(c.getSource(), "Владелец: " + Config.get().ownerName);
                            return 1;
                        })))
                .then(ClientCommandManager.literal("on").executes(c -> {
                    Config.get().enabled = true;
                    Config.save();
                    say(c.getSource(), "Включён");
                    return 1;
                }))
                .then(ClientCommandManager.literal("off").executes(c -> {
                    Config.get().enabled = false;
                    Config.save();
                    say(c.getSource(), "Выключен");
                    return 1;
                }))
                .then(ClientCommandManager.literal("chat")
                        .then(ClientCommandManager.literal("on").executes(c -> {
                            Config.get().speakInChat = true;
                            Config.save();
                            say(c.getSource(), "Реплики идут в настоящий чат");
                            return 1;
                        }))
                        .then(ClientCommandManager.literal("off").executes(c -> {
                            Config.get().speakInChat = false;
                            Config.save();
                            say(c.getSource(), "Реплики только на твоём экране");
                            return 1;
                        })))
                .then(ClientCommandManager.literal("follow").executes(c -> {
                    Bot.INSTANCE.setOrder(Order.FOLLOW);
                    return 1;
                }))
                .then(ClientCommandManager.literal("stay").executes(c -> {
                    Bot.INSTANCE.setOrder(Order.STAY);
                    return 1;
                }))
                .then(ClientCommandManager.literal("wood")
                        .executes(c -> {
                            Bot.INSTANCE.woodTarget = 16;
                            Bot.INSTANCE.setOrder(Order.WOOD);
                            return 1;
                        })
                        .then(ClientCommandManager.argument("count", IntegerArgumentType.integer(1, 256)).executes(c -> {
                            Bot.INSTANCE.woodTarget = IntegerArgumentType.getInteger(c, "count");
                            Bot.INSTANCE.setOrder(Order.WOOD);
                            return 1;
                        })))
                .then(ClientCommandManager.literal("status").executes(c -> {
                    Config cfg = Config.get();
                    say(c.getSource(), "ник=" + cfg.playerName + ", характер=" + cfg.character + ", владелец="
                            + (cfg.ownerName.isBlank() ? "(ближайший)" : cfg.ownerName)
                            + ", активен=" + Bot.INSTANCE.active + ", приказ=" + Bot.INSTANCE.order);
                    return 1;
                })));
    }
}
