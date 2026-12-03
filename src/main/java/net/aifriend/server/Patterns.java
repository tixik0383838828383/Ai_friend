package net.aifriend.server;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.aifriend.AiFriendClient;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Регулярки, по которым бот понимает сообщения серверов (русский и английский плагины).
 * Свои паттерны хранятся в config/aifriend_patterns.json и добавляются командой /aifriend teach.
 * Сервер может писать иначе — для этого есть самообучение: нераспознанные строки попадают в ServerLog.
 */
public final class Patterns {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("aifriend_patterns.json");
    private static final int FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;

    private static final Map<Kind, List<Pattern>> DEFAULTS = new EnumMap<>(Kind.class);
    private static final Map<Kind, List<String>> CUSTOM = new EnumMap<>(Kind.class);
    private static final Map<Kind, List<Pattern>> ALL = new EnumMap<>(Kind.class);

    public record Hit(Kind kind, Matcher m) {}

    static {
        def(Kind.COUNTDOWN,
                "(?:через|in|within)\\s+(\\d+)\\s*(?:сек\\w*|с(?![\\p{L}])|seconds?|secs?|s(?![\\p{L}]))",
                "(?:телепортаци\\w+|teleport\\w*)\\D{0,40}?(\\d+)\\s*(?:сек\\w*|seconds?|secs?)",
                "(?:не двигайтесь|не шевелитесь|don'?t move|do not move|stand still|hold still)\\D{0,60}?(\\d+)");
        def(Kind.DONT_MOVE,
                "(?:не двигайтесь|не двигайся|не шевелитесь|don'?t move|do not move|stand still|hold still)");
        def(Kind.COOLDOWN,
                "(?:cooldown|кулдаун|перезарядк\\w*|следующ\\w+\\s+телепорт\\w*|next teleport|до\\s+следующего|you must wait|подождите|wait\\s+\\d|осталось|remaining|try again in|повторите через|please wait)");
        def(Kind.COST,
                "(?:стоимость|стоит|цена|cost|costs|price|fee|плата|will cost)\\D{0,25}?(\\d+(?:[.,]\\d+)?)");
        def(Kind.NO_MONEY,
                "(?:недостаточно\\s+(?:средств|денег|монет)|не хватает\\s+(?:денег|средств)|not enough (?:money|funds|coins)|insufficient (?:funds|money)|can'?t afford|нет денег)");
        def(Kind.CANCELLED,
                "(?:телепортаци\\w+\\s+(?:отменена|прервана)|teleport\\w*\\s+(?:cancel\\w*|interrupted|aborted)|вы подвигались|you moved|движение отменил\\w*)");
        def(Kind.SUCCESS,
                "(?:телепортирован\\w*|вы (?:были )?телепортировал\\w*|teleported|teleport(?:ation)? complete|телепортация завершена|успешно телепортир\\w*)");
        def(Kind.NO_PERMISSION,
                "(?:у вас нет (?:прав|разрешени\\w+)|you (?:do not|don'?t) have permission|нет доступа|недостаточно прав|no permission)");
        def(Kind.UNKNOWN_COMMAND,
                "(?:unknown (?:or incomplete )?command|неизвестная команда|команда не найдена|такой команды нет)");
        def(Kind.NO_HOME,
                "(?:у вас нет дома|дом не найден|home not found|you (?:do not|don'?t) have a home|no home set|не установили дом|home .{0,30} does not exist|нет такого дома)");
        def(Kind.NO_WARP,
                "(?:варп.{0,30}не найден|warp.{0,30}(?:not found|does not exist)|такого варпа нет|unknown warp|нет такого варпа)");
        def(Kind.BALANCE,
                "(?:баланс|balance|на счету|ваш счёт|ваш счет)\\D{0,15}?(\\d[\\d\\s.,]*)");
        def(Kind.TPA_REQUEST,
                "(\\w{3,16})\\s+(?:просит телепортироваться|хочет телепортироваться|запросил телепорт\\w*|wants to teleport to you|has requested to teleport to you|sent you a teleport request|requested to teleport)",
                "(?:игрок|player)\\s+(\\w{3,16})\\s+(?:отправил вам запрос|sent you)");
        def(Kind.REGION_ENTER,
                "(?:вы вошли в|вы вступили в|you have entered|you entered|you are now entering|entering|добро пожаловать (?:в|на)|welcome to)\\s+(?:регион\\s+|территори[юи]\\s+|приват\\s+|claim\\s+|region\\s+|the\\s+)?(.+?)(?:[.!]|$)");
        def(Kind.REGION_LEAVE,
                "(?:вы (?:покинули|вышли из)|you (?:have )?(?:left|exited)|you are now leaving|leaving|farewell)");
        def(Kind.PROTECTED,
                "(?:вы)?\\s*не можете\\s+(?:ломать|строить|разрушать|взаимодействовать|ставить|открыть|открывать)",
                "(?:you\\s+)?(?:can'?t|cannot|are not allowed to|don'?t have permission to)\\s+(?:break|build|place|interact|use|destroy|open)",
                "this (?:area|land|region|claim|chunk) is (?:protected|claimed)",
                "эта территория (?:защищена|приватна)",
                "в этом регионе (?:нельзя|запрещено)",
                "(?:that|this) (?:belongs|is owned) to",
                "(?:принадлежит|заприватил\\w*)");
        def(Kind.WARP_LIST,
                "(?:warps?|варпы)\\s*(?:\\(\\d+\\))?\\s*[:\\-]\\s*(.+)");
        def(Kind.HOME_LIST,
                "(?:homes?|дома|ваши дома)\\s*(?:\\(\\d+\\))?\\s*[:\\-]\\s*(.+)");
        load();
    }

    private Patterns() {}

    private static void def(Kind k, String... regexes) {
        List<Pattern> l = new ArrayList<>();
        for (String r : regexes) l.add(Pattern.compile(r, FLAGS));
        DEFAULTS.put(k, l);
    }

    private static void rebuild() {
        ALL.clear();
        for (Kind k : Kind.values()) {
            List<Pattern> l = new ArrayList<>(DEFAULTS.getOrDefault(k, List.of()));
            for (String r : CUSTOM.getOrDefault(k, List.of())) {
                try {
                    l.add(Pattern.compile(r, FLAGS));
                } catch (Exception e) {
                    AiFriendClient.LOG.warn("Плохая регулярка {}: {}", k, r);
                }
            }
            ALL.put(k, l);
        }
    }

    private static void load() {
        try {
            if (Files.exists(FILE)) {
                try (Reader r = Files.newBufferedReader(FILE, StandardCharsets.UTF_8)) {
                    Map<Kind, List<String>> m = GSON.fromJson(r, new TypeToken<Map<Kind, List<String>>>() {}.getType());
                    if (m != null) CUSTOM.putAll(m);
                }
            }
        } catch (Exception e) {
            AiFriendClient.LOG.warn("Не прочитал {}", FILE, e);
        }
        rebuild();
    }

    private static void save() {
        try (Writer w = Files.newBufferedWriter(FILE, StandardCharsets.UTF_8)) {
            GSON.toJson(CUSTOM, w);
        } catch (Exception e) {
            AiFriendClient.LOG.warn("Не сохранил {}", FILE, e);
        }
    }

    /** Все типы, которые подошли к строке (одна строка может быть и ценой, и обратным отсчётом). */
    public static List<Hit> classify(String text) {
        List<Hit> hits = new ArrayList<>();
        for (Kind k : Kind.values()) {
            for (Pattern p : ALL.getOrDefault(k, List.of())) {
                Matcher m = p.matcher(text);
                if (m.find()) {
                    hits.add(new Hit(k, m));
                    break;
                }
            }
        }
        return hits;
    }

    /** Добавляет свою регулярку. Возвращает null, если всё ок, иначе текст ошибки. */
    public static String teach(Kind k, String regex) {
        try {
            Pattern.compile(regex, FLAGS);
        } catch (Exception e) {
            return "Не регулярка: " + e.getMessage();
        }
        CUSTOM.computeIfAbsent(k, x -> new ArrayList<>()).add(regex);
        save();
        rebuild();
        return null;
    }

    /** Из примера сообщения делает регулярку: экранирует текст, числа заменяет на (\d+). */
    public static String generalize(String example) {
        String q = Pattern.quote(example.trim());
        // Pattern.quote оборачивает в \Q..\E; числа выносим из кавычек
        return q.replaceAll("\\d+", "\\\\E(\\\\d+)\\\\Q");
    }

    public static void reset() {
        CUSTOM.clear();
        save();
        rebuild();
    }
}
