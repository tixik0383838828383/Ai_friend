package net.aifriend.link;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Автообнаружение: клиент бота пишет файл ~/.aifriend/link-&lt;порт&gt;.json (порт + одноразовый токен),
 * клиент хозяина читает эти файлы сам — ничего копировать вручную не нужно.
 */
public final class LinkRegistry {
    public record Entry(int port, String token, String name, File file) {}

    public static final String TOKEN = UUID.randomUUID().toString();
    private static File mine;

    private LinkRegistry() {}

    private static File dir() {
        File d = new File(System.getProperty("user.home"), ".aifriend");
        d.mkdirs();
        return d;
    }

    public static synchronized void publish(int port, String name) {
        try {
            File f = new File(dir(), "link-" + port + ".json");
            JsonObject o = new JsonObject();
            o.addProperty("port", port);
            o.addProperty("token", TOKEN);
            o.addProperty("name", name);
            Files.writeString(f.toPath(), o.toString(), StandardCharsets.UTF_8);
            f.deleteOnExit();
            mine = f;
        } catch (Exception ignored) {
            // без файла работает только прямой режим
        }
    }

    public static synchronized void unpublish() {
        if (mine != null) mine.delete();
        mine = null;
    }

    public static List<Entry> list() {
        List<Entry> out = new ArrayList<>();
        File[] fs = dir().listFiles((d, n) -> n.startsWith("link-") && n.endsWith(".json"));
        if (fs == null) return out;
        for (File f : fs) {
            try {
                JsonObject o = JsonParser.parseString(Files.readString(f.toPath(), StandardCharsets.UTF_8)).getAsJsonObject();
                out.add(new Entry(o.get("port").getAsInt(), o.get("token").getAsString(),
                        o.has("name") ? o.get("name").getAsString() : "?", f));
            } catch (Exception ignored) {
                // битый файл пропускаем
            }
        }
        return out;
    }
}
