package net.aifriend.talk;

import java.io.BufferedReader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.aifriend.AiFriendClient;
import net.aifriend.persona.Persona;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;

/**
 * Реплики лежат в assets/aifriend/lines/&lt;характер&gt;/&lt;ключ&gt;.md в формате оригинального Бори:
 * «N. текст [условие] [пауза 1]». Для Бори берутся только его реплики. Для остальных характеров:
 * их собственные (уникальные) реплики + реплики Бори без кошачьих слов, так что выбор остаётся большим.
 */
public final class LineBank {
    public record Seg(String text, int delayTicks) {}

    public record Line(List<Seg> segs, Set<String> conds, Set<String> vars) {}

    private static final Pattern VAR = Pattern.compile("\\{(\\w+)\\}");
    private static final Set<String> VARS = Set.of("t", "cost", "dest", "who", "region");
    private static final Pattern ITEM = Pattern.compile("^\\s*\\d+\\.\\s*(.+)$");
    private static final Pattern TAG = Pattern.compile("\\[([^\\]]*)\\]");
    private static final Pattern PAUSE = Pattern.compile("^пауза\\s+(\\d+(?:[.,]\\d+)?)$");
    private static final Pattern CAT = Pattern.compile(
            "(?iu)(?<![а-яё])(кот(?![а-яё])|кота|коту|котом|котик|кошк|кошач|лап|шерст|хвост|рыб|мурч|мяу|когт|усы|усов)");
    /** Условия оригинала, которые бот умеет проверять (см. Bot.flags). Остальные теги — это «взгляд/голос/настроение» и игнорируются. */
    private static final Set<String> CONDITIONS = Set.of(
            "тебе", "нет других", "впервые", "уже видел", "один раз", "есть шерсть", "стриженая", "ручной", "дикий",
            "сидит", "не сидит", "с торговцем", "без торговца", "встречал торговца", "не встречал торговца", "первой",
            "летает", "висит", "в снегу", "не в снегу", "высоко", "полнолуние", "близко", "рядом", "видел", "у реки",
            "есть кровать", "нет кровати", "есть укрытие", "под крышей", "не под крышей", "нарочно", "случайно");

    private final Map<String, List<Line>> cache = new HashMap<>();
    private String cachedFor = "";

    private List<Line> read(String folder, String key) {
        List<Line> out = new ArrayList<>();
        ResourceLocation rl = ResourceLocation.fromNamespaceAndPath(AiFriendClient.ID, "lines/" + folder + "/" + key + ".md");
        Optional<Resource> res = Minecraft.getInstance().getResourceManager().getResource(rl);
        if (res.isEmpty()) return out;
        try (BufferedReader br = res.get().openAsReader()) {
            String s;
            while ((s = br.readLine()) != null) {
                Matcher m = ITEM.matcher(s);
                if (!m.matches()) continue;
                Line l = parse(m.group(1));
                if (l != null) out.add(l);
            }
        } catch (Exception e) {
            AiFriendClient.LOG.warn("Не прочитал реплики {}", rl, e);
        }
        return out;
    }

    private static Line parse(String raw) {
        Set<String> vars = new HashSet<>();
        Matcher vm = VAR.matcher(raw);
        while (vm.find()) {
            if (!VARS.contains(vm.group(1))) return null; // подстановки оригинала пока не поддерживаются
            vars.add(vm.group(1));
        }
        Set<String> conds = new HashSet<>();
        Matcher m = TAG.matcher(raw);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String tag = m.group(1).trim();
            Matcher pm = PAUSE.matcher(tag);
            if (pm.matches()) {
                m.appendReplacement(sb, "\u0001" + pm.group(1).replace(',', '.') + "\u0001");
            } else {
                if (CONDITIONS.contains(tag)) conds.add(tag);
                m.appendReplacement(sb, "");
            }
        }
        m.appendTail(sb);
        String[] parts = sb.toString().split("\u0001", -1);
        List<Seg> segs = new ArrayList<>();
        String first = parts[0].trim();
        if (!first.isEmpty()) segs.add(new Seg(first, 0));
        for (int i = 1; i + 1 < parts.length; i += 2) {
            int delay = (int) (Double.parseDouble(parts[i]) * 20);
            String t = parts[i + 1].trim();
            if (!t.isEmpty()) segs.add(new Seg(t, delay));
        }
        if (segs.isEmpty()) return null;
        return new Line(segs, conds, vars);
    }

    public List<Line> pool(Persona persona, String key) {
        if (!persona.id().equals(cachedFor)) {
            cache.clear();
            cachedFor = persona.id();
        }
        return cache.computeIfAbsent(key, k -> {
            List<Line> pool = new ArrayList<>();
            if (persona == Persona.BORYA) {
                pool.addAll(read("borya", k));
            } else {
                List<Line> own = read(persona.id(), k);
                for (int i = 0; i < 3; i++) pool.addAll(own); // свои реплики выпадают чаще
                for (Line l : read("borya", k)) {
                    boolean cat = false;
                    for (Seg s : l.segs()) {
                        if (CAT.matcher(s.text()).find()) {
                            cat = true;
                            break;
                        }
                    }
                    if (!cat) pool.add(l);
                }
            }
            return pool;
        });
    }

    public void clear() {
        cache.clear();
    }
}
