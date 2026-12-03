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
            try (Socket s = new Socket()) {
                s.connect(new InetSocketAddress("127.0.0.1", Config.get().linkPort), 400);
                s.setSoTimeout(2500);
                req.addProperty("token", Config.get().linkToken);
                PrintWriter w = new PrintWriter(s.getOutputStream(), true, StandardCharsets.UTF_8);
                w.println(req);
                BufferedReader r = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
                String line = r.readLine();
                return line == null ? err("пустой ответ") : JsonParser.parseString(line).getAsJsonObject();
            } catch (Exception e) {
                return err("нет связи с окном бота (" + e.getClass().getSimpleName() + ")");
            }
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
