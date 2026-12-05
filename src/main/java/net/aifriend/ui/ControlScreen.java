package net.aifriend.ui;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import net.aifriend.link.LinkClient;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Окно управления ботом: приказы, телепорты, оплата и статус. Работает и из основного клиента
 * (через локальный канал), и из клиента самого бота.
 */
public final class ControlScreen extends Screen {
    private final Screen parent;
    private volatile JsonObject status = new JsonObject();
    private int refreshIn;
    private EditBox woodCount;
    private EditBox chatBox;
    private int warpIdx;
    private int homeIdx;
    private String lastReply = "";
    private EditBox nameBox;
    private static final String[] CHARS = {"borya", "player", "claude"};
    private static final String[] SPEAK = {"local", "chat", "whisper"};
    private static final String[] ROLES = {"auto", "bot", "owner"};

    private static String next(String[] arr, String cur) {
        for (int i = 0; i < arr.length; i++) if (arr[i].equals(cur)) return arr[(i + 1) % arr.length];
        return arr[0];
    }

    public ControlScreen(Screen parent) {
        super(Component.literal("AI Friend — управление"));
        this.parent = parent;
    }

    private void send(String cmd, String arg) {
        send(LinkClient.cmd(cmd, arg));
    }

    private void send(JsonObject req) {
        LinkClient.send(req).thenAccept(o -> {
            if (o.has("reply") && !o.get("reply").isJsonNull()) lastReply = o.get("reply").getAsString();
            status = o;
        });
    }

    private void tp(String type, String arg) {
        JsonObject o = LinkClient.cmd("tp", arg);
        o.addProperty("type", type);
        send(o);
    }

    private static List<String> list(JsonObject o, String key) {
        List<String> out = new ArrayList<>();
        if (o.has(key) && o.get(key).isJsonArray()) {
            JsonArray a = o.getAsJsonArray(key);
            for (JsonElement e : a) out.add(e.getAsString());
        }
        return out;
    }

    @Override
    protected void init() {
        int x = 10;
        int y = 30;
        int w = 110;
        addRenderableWidget(Button.builder(Component.literal("За мной"), b -> send("follow", "")).bounds(x, y, w, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Стой"), b -> send("stay", "")).bounds(x, y + 24, w, 20).build());
        woodCount = new EditBox(this.font, x + 60, y + 48, 50, 20, Component.literal("N"));
        woodCount.setValue("16");
        addRenderableWidget(woodCount);
        addRenderableWidget(Button.builder(Component.literal("Дерево"), b -> send("wood", woodCount.getValue())).bounds(x, y + 48, 56, 20).build());

        addRenderableWidget(Button.builder(Component.literal("Домой"), b -> {
            List<String> homes = list(status, "homes");
            tp("home", homes.isEmpty() ? "" : homes.get(homeIdx++ % homes.size()));
        }).bounds(x, y + 80, w, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Спавн"), b -> tp("spawn", "")).bounds(x, y + 104, w, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Варп (по кругу)"), b -> {
            List<String> warps = list(status, "warps");
            if (!warps.isEmpty()) tp("warp", warps.get(warpIdx++ % warps.size()));
            else lastReply = "варпы неизвестны — нажми «Узнать варпы»";
        }).bounds(x, y + 128, w, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Ко мне (tpa)"), b -> send("say", "ко мне")).bounds(x, y + 152, w, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Узнать варпы"), b -> send("scan", "")).bounds(x, y + 176, w, 20).build());

        addRenderableWidget(Button.builder(Component.literal("Оплатить: да"), b -> send("pay", "yes")).bounds(x, y + 208, 54, 20).build());
        addRenderableWidget(Button.builder(Component.literal("нет"), b -> send("pay", "no")).bounds(x + 58, y + 208, 52, 20).build());

        int x2 = 125;
        addRenderableWidget(Button.builder(Component.literal("Инструменты"), b -> send("tools", "")).bounds(x2, y, w, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Камень"), b -> send("mine", "камень")).bounds(x2, y + 24, w, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Уголь"), b -> send("mine", "уголь")).bounds(x2, y + 48, w, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Железо"), b -> send("mine", "железо")).bounds(x2, y + 72, w, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Алмазы"), b -> send("mine", "алмазы")).bounds(x2, y + 96, w, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Переплавить"), b -> send("smelt", "")).bounds(x2, y + 128, w, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Построить хижину"), b -> send("build", "")).bounds(x2, y + 152, w, 20).build());

        chatBox = new EditBox(this.font, 130, this.height - 50, this.width - 200, 20, Component.literal("Сказать боту"));
        chatBox.setMaxLength(100);
        addRenderableWidget(chatBox);
        addRenderableWidget(Button.builder(Component.literal("Сказать"), b -> {
            if (!chatBox.getValue().isBlank()) {
                send("say", chatBox.getValue());
                chatBox.setValue("");
            }
        }).bounds(this.width - 65, this.height - 50, 55, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Закрыть"), b -> onClose()).bounds(this.width - 65, 5, 55, 20).build());
        // ---- свои дома/варпы ----
        int by = this.height - 100;
        nameBox = new EditBox(this.font, 10, by, 110, 20, Component.literal("имя дома"));
        nameBox.setMaxLength(32);
        addRenderableWidget(nameBox);
        addRenderableWidget(Button.builder(Component.literal("+Дом"), b -> addName("addhome")).bounds(125, by, 44, 20).build());
        addRenderableWidget(Button.builder(Component.literal("+Варп"), b -> addName("addwarp")).bounds(172, by, 48, 20).build());
        addRenderableWidget(Button.builder(Component.literal("−Дом"), b -> addName("delhome")).bounds(223, by, 44, 20).build());
        addRenderableWidget(Button.builder(Component.literal("−Варп"), b -> addName("delwarp")).bounds(270, by, 48, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Забыть регионы"), b -> send("forget", "")).bounds(322, by, 100, 20).build());
        // ---- настройки бота удалённо ----
        int sy = this.height - 74;
        addRenderableWidget(Button.builder(Component.literal("Пауза"), b -> send("pause", "")).bounds(10, sy, 60, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Характер"), b -> cfg("character=" + next(CHARS, s(status, "character")))).bounds(74, sy, 66, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Речь"), b -> cfg("speak=" + next(SPEAK, s(status, "speak")))).bounds(144, sy, 50, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Мосты"), b -> cfg("scaffold=" + (status.has("scaffold") && status.get("scaffold").getAsBoolean() ? "0" : "1"))).bounds(198, sy, 50, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Туннели"), b -> cfg("tunnel=" + (status.has("tunnel") && status.get("tunnel").getAsBoolean() ? "0" : "1"))).bounds(252, sy, 58, 20).build());
        send("status", "");
    }

    private void addName(String cmd) {
        if (nameBox.getValue().isBlank()) return;
        send(cmd, nameBox.getValue().trim());
        if (cmd.startsWith("add")) nameBox.setValue("");
    }

    private void cfg(String kv) {
        send("cfg", kv);
    }

    @Override
    public void tick() {
        if (--refreshIn <= 0) {
            refreshIn = 20;
            send("status", "");
        }
    }

    private static String s(JsonObject o, String k) {
        return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : "";
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        super.render(g, mouseX, mouseY, delta);
        g.drawString(this.font, this.title, 10, 10, 0xFFFFFF);
        JsonObject o = status;
        int x = 250;
        int y = 30;
        int dy = 12;
        if (o.has("error")) {
            g.drawString(this.font, "Связь: " + s(o, "error"), x, y, 0xFF8080);
            g.drawString(this.font, "Запусти второй клиент с модом — связь найдётся сама (через папку ~/.aifriend).", x, y + dy, 0xA0A0A0);
            return;
        }
        if (!o.has("active") || !o.get("active").getAsBoolean()) {
            g.drawString(this.font, "Бот не активен (ник «" + s(o, "name") + "» не запущен или выключен).", x, y, 0xFFC080);
            return;
        }
        g.drawString(this.font, s(o, "name") + " — " + s(o, "persona"), x, y, 0xFFFFFF);
        g.drawString(this.font, "Речь: " + s(o, "speak") + "   мосты: " + s(o, "scaffold") + "   туннели: " + s(o, "tunnel")
                + (o.has("paused") && o.get("paused").getAsBoolean() ? "   ПАУЗА" : "")
                + (o.has("yield") && o.get("yield").getAsBoolean() && !(o.has("paused") && o.get("paused").getAsBoolean()) ? "   (человек за рулём)" : ""), x, y + dy * 10, 0xA0A0FF);
        g.drawString(this.font, "Делает: " + s(o, "task") + "   (приказ: " + s(o, "order") + ")", x, y + dy, 0xE0E0E0);
        g.drawString(this.font, "HP " + s(o, "hp") + "   еда " + s(o, "food") + "   позиция " + s(o, "pos"), x, y + dy * 2, 0xE0E0E0);
        g.drawString(this.font, "Регион: " + s(o, "region") + (o.has("near") && o.get("near").getAsBoolean() ? "  (рядом чужой)" : ""), x, y + dy * 3, 0xE0E0E0);
        g.drawString(this.font, "Телепорт: " + s(o, "tp"), x, y + dy * 4, 0xE0E0E0);
        if (!s(o, "pending").isEmpty()) {
            g.drawString(this.font, "Ждёт «да/нет» на оплату: " + s(o, "pending"), x, y + dy * 5, 0xFFD060);
        }
        g.drawString(this.font, "Варпы: " + list(o, "warps"), x, y + dy * 6, 0xA0A0A0);
        g.drawString(this.font, "Дома: " + list(o, "homes"), x, y + dy * 7, 0xA0A0A0);
        if (o.has("cooldowns") && o.get("cooldowns").isJsonObject() && !o.getAsJsonObject("cooldowns").isEmpty()) {
            g.drawString(this.font, "Кулдауны (с): " + o.getAsJsonObject("cooldowns"), x, y + dy * 8, 0xFF9090);
        }
        if (!lastReply.isEmpty()) g.drawString(this.font, "› " + lastReply, x, y + dy * 9, 0xFFD060);
        int ly = y + dy * 11;
        for (String n : list(o, "notes")) {
            g.drawString(this.font, "· " + n, x, ly, 0xFFB070);
            ly += dy;
        }
        g.drawString(this.font, "Что бот говорил:", x, ly, 0x808080);
        for (String line : list(o, "log")) {
            ly += dy;
            g.drawString(this.font, line, x, ly, 0xC0C0C0);
        }
    }

    @Override
    public void onClose() {
        this.minecraft.setScreen(parent);
    }
}
