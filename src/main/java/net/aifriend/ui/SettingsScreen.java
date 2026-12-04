package net.aifriend.ui;

import net.aifriend.Config;
import net.aifriend.persona.Persona;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Настройки мода прямо в игре (клавиша K). */
public final class SettingsScreen extends Screen {
    private final Screen parent;
    private EditBox nameBox;
    private EditBox ownerBox;
    private Button charButton;
    private Button enabledButton;
    private Button chatButton;
    private Persona persona;
    private boolean enabled;
    private String speakMode;
    private String role;
    private boolean scaffold;
    private boolean tunnel;
    private Button roleButton;
    private Button scaffoldButton;
    private Button tunnelButton;

    public SettingsScreen(Screen parent) {
        super(Component.literal("AI Friend"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        Config c = Config.get();
        persona = c.persona();
        enabled = c.enabled;
        speakMode = c.speakMode == null ? "local" : c.speakMode;
        role = c.role == null ? "auto" : c.role;
        scaffold = c.scaffold;
        tunnel = c.tunnel;
        int cx = this.width / 2;

        nameBox = new EditBox(this.font, cx - 100, 40, 150, 20, Component.literal("Ник"));
        nameBox.setMaxLength(16);
        nameBox.setValue(c.playerName);
        addRenderableWidget(nameBox);
        addRenderableWidget(Button.builder(Component.literal("Мой"), b -> nameBox.setValue(this.minecraft.getUser().getName()))
                .bounds(cx + 55, 40, 45, 20).build());

        ownerBox = new EditBox(this.font, cx - 100, 80, 200, 20, Component.literal("Владелец"));
        ownerBox.setMaxLength(16);
        ownerBox.setValue(c.ownerName);
        addRenderableWidget(ownerBox);

        charButton = Button.builder(charText(), b -> {
            persona = persona.next();
            b.setMessage(charText());
        }).bounds(cx - 100, 110, 200, 20).build();
        addRenderableWidget(charButton);

        enabledButton = Button.builder(enabledText(), b -> {
            enabled = !enabled;
            b.setMessage(enabledText());
        }).bounds(cx - 100, 135, 200, 20).build();
        addRenderableWidget(enabledButton);

        chatButton = Button.builder(chatText(), b -> {
            speakMode = switch (speakMode) {
                case "local" -> "chat";
                case "chat" -> "whisper";
                default -> "local";
            };
            b.setMessage(chatText());
        }).bounds(cx - 100, 160, 200, 20).build();
        addRenderableWidget(chatButton);

        roleButton = Button.builder(roleText(), b -> {
            role = switch (role) {
                case "auto" -> "bot";
                case "bot" -> "owner";
                default -> "auto";
            };
            b.setMessage(roleText());
        }).bounds(cx - 100, 185, 200, 20).build();
        addRenderableWidget(roleButton);

        scaffoldButton = Button.builder(Component.literal("Мосты/столбы: " + (scaffold ? "да" : "нет")), b -> {
            scaffold = !scaffold;
            b.setMessage(Component.literal("Мосты/столбы: " + (scaffold ? "да" : "нет")));
        }).bounds(cx - 100, 210, 98, 20).build();
        addRenderableWidget(scaffoldButton);
        tunnelButton = Button.builder(Component.literal("Туннели: " + (tunnel ? "да" : "нет")), b -> {
            tunnel = !tunnel;
            b.setMessage(Component.literal("Туннели: " + (tunnel ? "да" : "нет")));
        }).bounds(cx + 2, 210, 98, 20).build();
        addRenderableWidget(tunnelButton);

        addRenderableWidget(Button.builder(Component.literal("Готово"), b -> onClose())
                .bounds(cx - 100, 235, 200, 20).build());
    }

    private Component charText() {
        return Component.literal("Характер: " + persona.title());
    }

    private Component enabledText() {
        return Component.literal("Бот: " + (enabled ? "включён" : "выключен"));
    }

    private Component chatText() {
        return Component.literal("Реплики: " + switch (speakMode) {
            case "chat" -> "в общий чат";
            case "whisper" -> "шёпотом хозяину (/msg)";
            default -> "только у меня на экране";
        });
    }

    private Component roleText() {
        return Component.literal("Это окно: " + switch (role) {
            case "bot" -> "бот (всегда)";
            case "owner" -> "я сам (бот выключен)";
            default -> "авто (бот, если ник = ник из настроек)";
        });
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        super.render(g, mouseX, mouseY, delta);
        int cx = this.width / 2;
        g.drawCenteredString(this.font, this.title, cx, 15, 0xFFFFFF);
        g.drawString(this.font, "Точный ник игрока, за которого играет бот", cx - 100, 29, 0xA0A0A0);
        g.drawString(this.font, "Ник владельца (пусто = ближайший игрок)", cx - 100, 69, 0xA0A0A0);
    }

    @Override
    public void onClose() {
        Config c = Config.get();
        c.playerName = nameBox.getValue().trim();
        c.ownerName = ownerBox.getValue().trim();
        c.character = persona.id();
        c.enabled = enabled;
        c.speakMode = speakMode;
        c.speakInChat = !speakMode.equals("local");
        c.role = role;
        c.scaffold = scaffold;
        c.tunnel = tunnel;
        Config.save();
        this.minecraft.setScreen(parent);
    }
}
