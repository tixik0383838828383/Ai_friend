package net.aifriend.server;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.aifriend.AiFriendClient;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;

/**
 * Всё, что бот узнал о конкретном сервере: шаблоны команд, кулдауны, цены, варпы/дома, карта регионов.
 * Хранится в config/aifriend_servers/&lt;адрес&gt;.json, поэтому «доученное» переживает перезапуск.
 */
public final class ServerProfile {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path DIR = FabricLoader.getInstance().getConfigDir().resolve("aifriend_servers");
    private static final Map<String, ServerProfile> CACHE = new HashMap<>();

    /** home/warp/spawn/back/tpa/tpaccept/tpdeny/sethome/balance/warps/homes. {name} и {player} подставляются. */
    public Map<String, String> cmds = defaults();
    public Map<String, Long> cooldownUntil = new HashMap<>();
    public Map<String, Double> costs = new HashMap<>();
    public Set<String> unavailable = new HashSet<>();
    public Map<String, String> cells = new HashMap<>();
    public List<String> warps = new ArrayList<>();
    public List<String> homes = new ArrayList<>();
    /** Команды, которыми можно спросить «чей это регион» (например, «rg info»). Пусто = не спрашивать. */
    public List<String> regionProbe = new ArrayList<>();
    /** Платные телепорты до этой суммы бот оплачивает сам, дороже — спрашивает владельца. */
    public double autoPayLimit = 0;

    private transient String key = "singleplayer";
    private transient boolean dirty;
    private transient long lastSave;

    private static Map<String, String> defaults() {
        Map<String, String> m = new HashMap<>();
        m.put("home", "home {name}");
        m.put("warp", "warp {name}");
        m.put("spawn", "spawn");
        m.put("back", "back");
        m.put("tpa", "tpa {player}");
        m.put("tpaccept", "tpaccept");
        m.put("tpdeny", "tpdeny");
        m.put("sethome", "sethome {name}");
        m.put("balance", "bal");
        m.put("warps", "warps");
        m.put("homes", "homes");
        m.put("msg", "msg");
        return m;
    }

    public static ServerProfile current(Minecraft mc) {
        String k = mc.getCurrentServer() != null ? mc.getCurrentServer().ip : "singleplayer";
        return CACHE.computeIfAbsent(k, ServerProfile::load);
    }

    private static ServerProfile load(String k) {
        ServerProfile p = null;
        Path f = DIR.resolve(k.replaceAll("[^A-Za-z0-9._-]", "_") + ".json");
        try {
            if (Files.exists(f)) {
                try (Reader r = Files.newBufferedReader(f, StandardCharsets.UTF_8)) {
                    p = GSON.fromJson(r, ServerProfile.class);
                }
            }
        } catch (Exception e) {
            AiFriendClient.LOG.warn("Не прочитал профиль сервера {}", f, e);
        }
        if (p == null) p = new ServerProfile();
        for (Map.Entry<String, String> e : defaults().entrySet()) p.cmds.putIfAbsent(e.getKey(), e.getValue());
        p.key = k;
        return p;
    }

    public void touch() {
        dirty = true;
    }

    /** Сохраняет не чаще раза в 5 секунд. */
    public void flush(long tick, boolean force) {
        if (!dirty || (!force && tick - lastSave < 100)) return;
        lastSave = tick;
        dirty = false;
        try {
            Files.createDirectories(DIR);
            Path f = DIR.resolve(key.replaceAll("[^A-Za-z0-9._-]", "_") + ".json");
            try (Writer w = Files.newBufferedWriter(f, StandardCharsets.UTF_8)) {
                GSON.toJson(this, w);
            }
        } catch (Exception e) {
            AiFriendClient.LOG.warn("Не сохранил профиль сервера", e);
        }
    }

    public long cooldownLeft(String k) {
        Long until = cooldownUntil.get(k);
        if (until == null) return 0;
        return Math.max(0, until - System.currentTimeMillis() / 1000);
    }

    public void setCooldown(String k, long seconds) {
        cooldownUntil.put(k, System.currentTimeMillis() / 1000 + seconds);
        touch();
    }

    public String key() {
        return key;
    }
}
