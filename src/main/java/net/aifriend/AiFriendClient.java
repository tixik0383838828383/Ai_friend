package net.aifriend;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.aifriend.server.ServerEvents;
import net.aifriend.ui.ControlScreen;
import net.aifriend.ui.SettingsScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.KeyMapping;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class AiFriendClient implements ClientModInitializer {
    public static final String ID = "aifriend";
    public static final Logger LOG = LoggerFactory.getLogger(ID);

    private static final Pattern ANGLE = Pattern.compile("^<([^>]{1,32})>\\s*(.*)$");
    private static final Pattern COLON = Pattern.compile("^\\[?([A-Za-z0-9_]{3,16})\\]?\\s*[:»>]\\s*(.*)$");

    private static final Pattern PM = Pattern.compile(
            "^(?:\\[?([A-Za-z0-9_]{3,16})\\]?\\s+(?:whispers(?: to you)?|шепчет(?: вам)?|tells you|говорит вам)\\s*[:,]\\s*(.+)"
                    + "|[\\[(]?\\s*(?:From\\s+)?([A-Za-z0-9_]{3,16})\\s*(?:->|→|»|>>|-&gt;)\\s*(?:me|you|я|мне|вам|Я|Мне)\\s*[\\])]?\\s*[:»]?\\s*(.+))$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static KeyMapping settingsKey;
    private static KeyMapping controlKey;
    private static KeyMapping pauseKey;

    @Override
    public void onInitializeClient() {
        Config.load();

        settingsKey = KeyBindingHelper.registerKeyBinding(
                new KeyMapping("key.aifriend.settings", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_K, "key.categories.aifriend"));

        controlKey = KeyBindingHelper.registerKeyBinding(
                new KeyMapping("key.aifriend.control", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_J, "key.categories.aifriend"));

        pauseKey = KeyBindingHelper.registerKeyBinding(
                new KeyMapping("key.aifriend.pause", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_P, "key.categories.aifriend"));

        ClientTickEvents.START_CLIENT_TICK.register(mc -> Bot.INSTANCE.tick(mc));
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (settingsKey.consumeClick()) {
                mc.setScreen(new SettingsScreen(mc.screen));
            }
            while (pauseKey.consumeClick()) {
                Bot.INSTANCE.paused = !Bot.INSTANCE.paused;
                if (mc.player != null) mc.player.displayClientMessage(net.minecraft.network.chat.Component.literal(
                        "[AI Friend] " + (Bot.INSTANCE.paused ? "пауза" : "работает")), true);
            }
            while (controlKey.consumeClick()) {
                mc.setScreen(new ControlScreen(mc.screen));
            }
        });

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            Commands.register(dispatcher);
            ServerCommands.register(dispatcher);
        });

        ClientReceiveMessageEvents.CHAT.register((message, signed, sender, params, time) -> {
            if (sender != null) Bot.INSTANCE.onChat(sender.getName(), strip(message.getString(), sender.getName()));
        });
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (overlay) return;
            String s = message.getString();
            ServerEvents.onMessage(s, false); // экшн-бар и титры ловит GuiMixin
            Matcher pm = PM.matcher(s);
            if (pm.matches()) { // личное сообщение: «Ник whispers to you: …», «[Ник -> я] …»
                String who = pm.group(1) != null ? pm.group(1) : pm.group(3);
                String txt = pm.group(2) != null ? pm.group(2) : pm.group(4);
                Bot.INSTANCE.onChat(who, txt);
                return;
            }
            Matcher m = ANGLE.matcher(s);
            if (!m.matches()) m = COLON.matcher(s);
            if (m.matches()) Bot.INSTANCE.onChat(m.group(1), m.group(2));
        });

        ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> Bot.INSTANCE.reset());
    }

    private static String strip(String s, String name) {
        Matcher m = ANGLE.matcher(s);
        return m.matches() ? m.group(2) : s;
    }
}
