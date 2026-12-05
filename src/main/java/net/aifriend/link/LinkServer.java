package net.aifriend.link;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import net.aifriend.AiFriendClient;
import net.aifriend.Config;
import net.minecraft.client.Minecraft;

/**
 * Локальный канал (только 127.0.0.1): клиент бота слушает порт, окно управления в основном клиенте шлёт приказы.
 * Каждая строка — JSON с токеном из config/aifriend.json. Так бота можно вести, не переключаясь на его окно.
 */
public final class LinkServer {
    private static volatile ServerSocket socket;

    private LinkServer() {}

    public static synchronized void ensureStarted() {
        if (socket != null && !socket.isClosed()) return;
        try {
            ServerSocket s = null;
            for (int port = Config.get().linkPort; port < Config.get().linkPort + 12 && s == null; port++) {
                try {
                    s = new ServerSocket(port, 4, InetAddress.getByName("127.0.0.1"));
                } catch (java.io.IOException busy) {
                    // порт занят другим клиентом — пробуем следующий
                }
            }
            if (s == null) throw new java.io.IOException("нет свободного порта");
            socket = s;
            final ServerSocket fs = s;
            LinkRegistry.publish(s.getLocalPort(), Minecraft.getInstance().getUser().getName());
            Thread t = new Thread(() -> accept(fs), "aifriend-link");
            t.setDaemon(true);
            t.start();
            AiFriendClient.LOG.info("Канал управления: 127.0.0.1:{}", s.getLocalPort());
        } catch (Exception e) {
            AiFriendClient.LOG.warn("Канал управления не запущен: {}", e.toString());
        }
    }

    private static void accept(ServerSocket s) {
        while (!s.isClosed()) {
            try {
                Socket c = s.accept();
                Thread t = new Thread(() -> serve(c), "aifriend-link-conn");
                t.setDaemon(true);
                t.start();
            } catch (Exception e) {
                return;
            }
        }
    }

    private static void serve(Socket c) {
        try (c;
             BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8));
             PrintWriter w = new PrintWriter(c.getOutputStream(), true, StandardCharsets.UTF_8)) {
            c.setSoTimeout(5000);
            String line = r.readLine();
            if (line == null || !line.startsWith("{")) return;
            JsonObject req = JsonParser.parseString(line).getAsJsonObject();
            String token = LinkRegistry.TOKEN;
            if ( !req.has("token") || !token.equals(req.get("token").getAsString())) {
                w.println("{\"error\":\"bad token\"}");
                return;
            }
            CompletableFuture<String> f = new CompletableFuture<>();
            Minecraft.getInstance().execute(() -> {
                try {
                    f.complete(Dispatch.run(req).toString());
                } catch (Exception e) {
                    f.complete("{\"error\":\"" + e.getClass().getSimpleName() + "\"}");
                }
            });
            w.println(f.get(2, TimeUnit.SECONDS));
        } catch (Exception ignored) {
            // клиент ушёл — ничего страшного
        }
    }
}
