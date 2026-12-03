package net.aifriend.server;

import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;

/** Системные строки сервера, которые бот не понял. Из них можно «доучить» паттерны: /aifriend teach. */
public final class ServerLog {
    private static final Deque<String> RECENT = new ArrayDeque<>();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("aifriend_unmatched.log");

    private ServerLog() {}

    public static void add(String line) {
        RECENT.addLast(line);
        while (RECENT.size() > 60) RECENT.removeFirst();
        try (Writer w = Files.newBufferedWriter(FILE, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND)) {
            if (Files.size(FILE) < 512 * 1024) w.write(LocalTime.now().withNano(0) + " " + line + "\n");
        } catch (Exception ignored) {
            // лог необязателен
        }
    }

    public static String last() {
        return RECENT.peekLast();
    }

    public static List<String> recent(int n) {
        List<String> all = new ArrayList<>(RECENT);
        return all.subList(Math.max(0, all.size() - n), all.size());
    }
}
