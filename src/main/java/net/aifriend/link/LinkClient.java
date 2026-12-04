package net.aifriend.link;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;
import net.aifriend.Bot;
import net.aifriend.Config;

/** Отправка приказа боту: напрямую, если бот в этом же клиенте, иначе по локальному каналу. */
public final class LinkClient {
    private LinkClient() {}

    public static CompletableFuture<JsonObject> send(JsonObject req) {
        if (Bot.INSTANCE.active) { // бот в этом окне — без сети
            CompletableFuture<JsonObject> f = new CompletableFuture<>();
            f.complete(Dispatch.run(req));
            return f;
        }
        return CompletableFuture.supplyAsync(() -> {
            java.util.List<LinkRegistry.Entry> es = LinkRegistry.list();
            if (es.isEmpty()) return err("бот не найден: запусти второй клиент с модом (папка ~/.aifriend пуста)");
            JsonObject last = null;
            for (LinkRegistry.Entry e : es) {
                try (Socket s = new Socket()) {
                    s.connect(new InetSocketAddress("127.0.0.1", e.port()), 400);
                    s.setSoTimeout(2500);
                    JsonObject r = new JsonObject();
                    req.entrySet().forEach(k -> r.add(k.getKey(), k.getValue()));
                    r.addProperty("token", e.token());
                    PrintWriter w = new PrintWriter(s.getOutputStream(), true, StandardCharsets.UTF_8);
                    w.println(r);
                    BufferedReader rd = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
                    String line = rd.readLine();
                    if (line == null) continue;
                    JsonObject res = JsonParser.parseString(line).getAsJsonObject();
                    if (res.has("active") && !res.get("active").getAsBoolean() && es.size() > 1) {
                        last = res;
                        continue;
                    }
                    return res;
                } catch (Exception ex) {
                    e.file().delete(); // клиент закрыт — убираем устаревшую запись
                }
            }
            return last != null ? last : err("нет связи с окном бота");
        });
    }

    public static JsonObject cmd(String cmd, String arg) {
        JsonObject o = new JsonObject();
        o.addProperty("cmd", cmd);
        o.addProperty("arg", arg);
        return o;
    }

    private static JsonObject err(String msg) {
        JsonObject o = new JsonObject();
        o.addProperty("error", msg);
        return o;
    }
}
