package net.aifriend;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import net.aifriend.persona.Persona;
import net.fabricmc.loader.api.FabricLoader;

/** Настройки мода (config/aifriend.json). Меняются командой /aifriend или экраном на клавише K. */
public final class Config {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("aifriend.json");

    /** Точный ник игрока, за которого играет бот. Пусто = бот выключен. */
    public String playerName = "";
    /** borya | player | claude */
    public String character = "borya";
    /** Ник игрока, за которым ходить и которому помогать. Пусто = ближайший игрок. */
    public String ownerName = "";
    public boolean enabled = true;
    /** Писать реплики в настоящий чат сервера (иначе только у себя на экране). */
    public boolean speakInChat = false;
    /** auto: бот только если ник клиента = playerName; bot: бот на этом клиенте всегда; owner: я хозяин, бот выключен. */
    public String role = "auto";
    /** Как бот говорит: local (только у себя на экране), chat (в общий чат), whisper (личкой хозяину). */
    public String speakMode = "local";
    /** Разрешить строить мосты и столбы из блоков, чтобы дойти до хозяина. */
    public boolean scaffold = true;
    /** Разрешить пробивать природные блоки (земля, камень, листва) на пути к хозяину. */
    public boolean tunnel = true;
    /** Порт и ключ локального канала: основное окно -> окно бота (только 127.0.0.1). */
    public int linkPort = 25599;
    public String linkToken = "";

    private static Config instance = new Config();

    public static Config get() {
        return instance;
    }

    public Persona persona() {
        return Persona.byId(character);
    }

    public static void load() {
        try {
            if (Files.exists(FILE)) {
                try (Reader r = Files.newBufferedReader(FILE, StandardCharsets.UTF_8)) {
                    Config c = GSON.fromJson(r, Config.class);
                    if (c != null) instance = c;
                }
            }
            if (instance.speakMode == null || instance.speakMode.isBlank()) instance.speakMode = instance.speakInChat ? "chat" : "local";
            if (instance.role == null || instance.role.isBlank()) instance.role = "auto";
            if (instance.linkToken == null || instance.linkToken.isBlank()) {
                instance.linkToken = java.util.UUID.randomUUID().toString().replace("-", "");
                save();
            } else if (!Files.exists(FILE)) {
                save();
            }
        } catch (Exception e) {
            AiFriendClient.LOG.warn("Не удалось прочитать конфиг", e);
        }
    }

    public static void save() {
        try (Writer w = Files.newBufferedWriter(FILE, StandardCharsets.UTF_8)) {
            GSON.toJson(instance, w);
        } catch (Exception e) {
            AiFriendClient.LOG.warn("Не удалось сохранить конфиг", e);
        }
    }
}
