package net.aifriend;

import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.aifriend.control.Input;
import net.aifriend.link.LinkServer;
import net.aifriend.control.Walker;
import net.aifriend.persona.Fear;
import net.aifriend.persona.Persona;
import net.aifriend.server.RegionTracker;
import net.aifriend.server.ServerProfile;
import net.aifriend.server.TeleportManager;
import net.aifriend.talk.Talker;
import net.aifriend.task.BuildTask;
import net.aifriend.task.EatTask;
import net.aifriend.task.FightTask;
import net.aifriend.task.FleeTask;
import net.aifriend.task.FollowTask;
import net.aifriend.task.Inv;
import net.aifriend.task.MineKind;
import net.aifriend.task.MineTask;
import net.aifriend.task.ShelterTask;
import net.aifriend.task.SleepTask;
import net.aifriend.task.SmeltTask;
import net.aifriend.task.Task;
import net.aifriend.task.ToolsTask;
import net.aifriend.task.WoodTask;
import net.aifriend.ui.SettingsScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;

/**
 * Мозг бота. Работает внутри клиента игрока с ником из настроек: каждый тик выбирает задачу
 * с наибольшим приоритетом и выставляет виртуальные клавиши. Окно игры может быть неактивным.
 */
public final class Bot {
    public static final Bot INSTANCE = new Bot();

    public Minecraft mc;
    public LocalPlayer p;
    public ClientLevel level;
    public Persona persona = Persona.BORYA;
    public final Talker talker = new Talker();
    public final Walker walker = new Walker();
    public final RegionTracker region = new RegionTracker();
    public final TeleportManager tp = new TeleportManager();
    public ServerProfile profile;
    public Order order = Order.FOLLOW;
    public int woodTarget = 16;
    public MineKind mineKind = MineKind.STONE;
    public int mineCount = 16;
    public final Deque<Order> resume = new ArrayDeque<>();
    public boolean toolsTried;
    public boolean gatherTried;
    public long tick;
    public List<LivingEntity> enemies = List.of();
    public Creeper creeper;
    public boolean active;

    private final List<Task> tasks = List.of(
            new FleeTask(), new FightTask(), new EatTask(), new SleepTask(),
            new ShelterTask(), new WoodTask(), new MineTask(), new ToolsTask(), new SmeltTask(), new BuildTask(),
            new FollowTask());
    private Task current;

    private boolean wasRaining, wasThunder, wasNight, wasSleeping, wasOnFire, wasInWater, met, asked;
    private BlockPos bed;
    private long bedChecked = -1000;
    private final Map<Long, Long> badBeds = new HashMap<>();

    private Bot() {}

    /** Возможности движения: плавает все, кроме боящихся воды; мосты/туннели — по настройкам и инвентарю. */
    public net.aifriend.control.Pathfinder.Caps caps() {
        Config c = Config.get();
        net.aifriend.control.Pathfinder.Caps k = new net.aifriend.control.Pathfinder.Caps();
        k.swim = !persona.fears().contains(Fear.WATER);
        k.place = c.scaffold && p != null && Inv.buildCount(this) >= 4;
        k.dig = c.tunnel && !region.inForeign();
        k.protect = pos -> region.isProtectedBlock(this, pos);
        return k;
    }

    public net.aifriend.control.Pathfinder.Caps capsBasic() {
        net.aifriend.control.Pathfinder.Caps k = caps();
        k.place = false;
        k.dig = false;
        return k;
    }

    /** Новый приказ владельца: сбрасывает цепочку «сначала это, потом то». */
    public void setOrder(Order o) {
        order = o;
        resume.clear();
        toolsTried = false;
        gatherTried = false;
        queuedKind = null;
    }

    /** Поставить приказ now, а после него — then (например, сначала инструменты, потом добыча). */
    public void chain(Order now, Order then) {
        resume.push(then);
        order = now;
    }

    /** Приказ выполнен: вернуться к отложенному или идти за владельцем. */
    public void finishOrder() {
        order = resume.isEmpty() ? Order.FOLLOW : resume.pop();
        if (order == Order.MINE && queuedKind != null) { // вернулись к отложенной добыче (после камня и инструментов)
            mineKind = queuedKind;
            mineCount = queuedCount;
            queuedKind = null;
        }
    }

    /** Последние заметки «почему так» — показываются в окне управления. */
    public final Deque<String> notes = new ArrayDeque<>();

    public void note(String s) {
        notes.addLast(s);
        while (notes.size() > 5) notes.removeFirst();
        AiFriendClient.LOG.info("[заметка] {}", s);
    }

    public MineKind queuedKind;
    public int queuedCount;

    // ---------- условия запуска ----------

    private static boolean allowed(Minecraft mc) {
        Config c = Config.get();
        if (!c.enabled || c.playerName.isBlank()) return false;
        if (mc.player == null || mc.level == null || mc.gameMode == null) return false;
        return switch (c.role == null ? "auto" : c.role) {
            case "owner" -> false; // этот клиент — человек, бот не включается
            case "bot" -> true;
            default -> mc.getUser().getName().equals(c.playerName); // точное совпадение ника
        };
    }

    /** Человек нажал клавиши движения: бот отдаёт управление на несколько секунд. */
    private boolean humanTouching(Minecraft mc) {
        if (mc.screen != null || !mc.isWindowActive()) return false;
        long w = mc.getWindow().getWindow();
        net.minecraft.client.Options o = mc.options;
        for (net.minecraft.client.KeyMapping k : new net.minecraft.client.KeyMapping[]{o.keyUp, o.keyDown, o.keyLeft, o.keyRight, o.keyJump}) {
            com.mojang.blaze3d.platform.InputConstants.Key key = net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper.getBoundKeyOf(k);
            if (key.getType() == com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM
                    && com.mojang.blaze3d.platform.InputConstants.isKeyDown(w, key.getValue())) return true;
        }
        return false;
    }

    public boolean paused;
    private long yieldUntil;

    public boolean yielding() {
        return paused || tick < yieldUntil;
    }

    public void reset() {
        active = false;
        current = null;
        walker.cancel();
        talker.reset();
        met = asked = false;
        wasRaining = wasThunder = wasNight = wasSleeping = wasOnFire = wasInWater = false;
        bed = null;
        order = Order.FOLLOW;
        region.reset();
        tp.reset();
        if (profile != null) profile.flush(tick, true);
        if (mc != null) Input.releaseAll(mc);
    }

    // ---------- главный тик ----------

    public void tick(Minecraft mc) {
        if (!allowed(mc) || mc.screen instanceof SettingsScreen) {
            if (active) {
                active = false;
                Input.releaseAll(mc);
                walker.cancel();
                current = null;
            }
            return;
        }
        this.mc = mc;
        this.p = mc.player;
        this.level = mc.level;
        this.profile = ServerProfile.current(mc);
        Persona wanted = Config.get().persona();
        if (wanted != persona) {
            persona = wanted;
            talker.reset();
        }
        if (!active) {
            active = true;
            LinkServer.ensureStarted();
            AiFriendClient.LOG.info("AI Friend активен: {} ({})", mc.getUser().getName(), persona.id());
        }
        tick++;
        mc.options.pauseOnLostFocus = false; // не ставить игру на паузу при неактивном окне

        if (p.isDeadOrDying()) {
            Input.releaseAll(mc);
            if (tick % 40 == 0) p.respawn();
            return;
        }
        if (p.isSpectator()) return;

        if (humanTouching(mc)) {
            yieldUntil = tick + 100;
            if (current != null) current.stop(this);
            current = null;
            walker.cancel();
        }
        if (yielding()) { // пауза или человек за рулём: клавиши не трогаем
            if (paused) {
                Input.releaseAll(mc);
                walker.cancel();
            }
            return;
        }
        Input.clear();
        refreshThreats();
        events();
        talker.tick(this);
        region.tick(this);
        tp.tick(this);
        if (tp.freeze(this)) { // идёт отсчёт телепорта: стоять смирно
            walker.cancel();
            Input.apply(mc);
            return;
        }
        run();
        Input.apply(mc);
    }

    private void run() {
        Task best = null;
        double bestScore = 0;
        for (Task t : tasks) {
            double s = t.score(this);
            if (t == current && s > 0) s += 5; // небольшой гистерезис
            if (s > bestScore) {
                bestScore = s;
                best = t;
            }
        }
        if (best != current) {
            if (current != null) current.stop(this);
            walker.cancel();
            current = best;
            if (current != null) current.start(this);
        }
        if (current != null) current.tick(this);
    }

    private void refreshThreats() {
        enemies = level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(14.0),
                e -> e instanceof Enemy && e.isAlive() && !(e instanceof NeutralMob nm && !nm.isAngry()));
        enemies.sort(Comparator.comparingDouble((LivingEntity e) -> p.distanceToSqr(e)));
        creeper = null;
        for (LivingEntity e : enemies) {
            if (e instanceof Creeper c) {
                creeper = c;
                break;
            }
        }
    }

    // ---------- события и реплики ----------

    private void events() {
        boolean raining = level.isRaining();
        if (raining && !wasRaining) talker.say(this, "rain_start", false);
        if (!raining && wasRaining) talker.say(this, "rain_end", false);
        wasRaining = raining;

        boolean thunder = level.isThundering();
        if (thunder && !wasThunder) talker.say(this, "lightning", persona.fears(Fear.LIGHTNING));
        wasThunder = thunder;

        boolean night = isNightOrStorm();
        if (night && !wasNight && bedPos() == null) talker.say(this, "no_bed", false, 2400);
        wasNight = night;

        boolean sleeping = p.isSleeping();
        if (sleeping && !wasSleeping) talker.say(this, "goodnight", true);
        if (!sleeping && wasSleeping) talker.say(this, "morning", true);
        wasSleeping = sleeping;

        boolean fire = p.isOnFire();
        if (fire && !wasOnFire) talker.say(this, "on_fire", true);
        wasOnFire = fire;

        boolean water = p.isInWater();
        if (water && !wasInWater) talker.say(this, "water_in", false);
        wasInWater = water;

        if (creeper != null && p.distanceTo(creeper) < 10) {
            talker.say(this, "foe_creeper", persona.fears(Fear.CREEPER), 400);
        }

        AbstractClientPlayer o = owner();
        if (!met && o != null) {
            met = true;
            talker.say(this, "first_meet", true);
        }
        if (o != null && persona.fears(Fear.DARK) && level.getRawBrightness(p.blockPosition(), 0) <= 4) {
            talker.say(this, "foe_with_you", false, 3000);
        }
        if (o != null && p.getFoodData().getFoodLevel() <= persona.eatBelow() && Inv.findFood(p) < 0) {
            talker.say(this, asked ? "hunger_remind" : "hunger_ask", true, 2400);
            asked = true;
        }
        if (p.getFoodData().getFoodLevel() > persona.eatBelow() + 2) asked = false;
    }

    public Set<String> flags() {
        Set<String> f = new HashSet<>();
        AbstractClientPlayer o = owner();
        if (o != null) {
            double d = p.distanceToSqr(o);
            if (d < 24 * 24) f.add("тебе");
            if (d < 36) {
                f.add("рядом");
                f.add("близко");
            }
        }
        BlockPos pos = p.blockPosition();
        if (level.canSeeSky(pos)) {
            f.add("не под крышей");
        } else {
            f.add("под крышей");
            f.add("есть укрытие");
        }
        if (level.getMoonPhase() == 0) f.add("полнолуние");
        if (pos.getY() > 100) f.add("высоко");
        f.add(bedPos() != null ? "есть кровать" : "нет кровати");
        return f;
    }

    // ---------- мир ----------

    public AbstractClientPlayer owner() {
        String want = Config.get().ownerName;
        AbstractClientPlayer bestPlayer = null;
        double bestDist = Double.MAX_VALUE;
        for (AbstractClientPlayer o : level.players()) {
            if (o == p || o.isSpectator()) continue;
            if (!want.isBlank() && !o.getName().getString().equalsIgnoreCase(want)) continue;
            double d = p.distanceToSqr(o);
            if (d < bestDist && d < 64 * 64) {
                bestDist = d;
                bestPlayer = o;
            }
        }
        return bestPlayer;
    }

    public boolean isNightOrStorm() {
        if (level.dimension() != Level.OVERWORLD) return false;
        if (level.isThundering()) return true;
        long t = level.getDayTime() % 24000L;
        return t >= 12542 && t <= 23459;
    }

    /** Хочет ли характер сейчас прятаться под крышу (дождь/гроза + соответствующий страх). */
    public boolean wantsCover() {
        return (persona.fears(Fear.RAIN) && level.isRaining()) || (persona.fears(Fear.LIGHTNING) && level.isThundering());
    }

    /** Ближайшая подходящая кровать в радиусе (кэшируется). */
    public BlockPos bedPos() {
        if (level == null || p == null) return null;
        if (tick - bedChecked < 60) return bed;
        bedChecked = tick;
        bed = null;
        double best = Double.MAX_VALUE;
        BlockPos c = p.blockPosition();
        for (int dx = -24; dx <= 24; dx++) {
            for (int dz = -24; dz <= 24; dz++) {
                for (int dy = -6; dy <= 6; dy++) {
                    BlockPos q = c.offset(dx, dy, dz);
                    if (!level.hasChunkAt(q)) continue;
                    if (!(level.getBlockState(q).getBlock() instanceof BedBlock)) continue;
                    Long until = badBeds.get(q.asLong());
                    if (until != null && tick < until) continue;
                    double d = q.distSqr(c);
                    if (d < best) {
                        best = d;
                        bed = q;
                    }
                }
            }
        }
        return bed;
    }

    public void badBed(BlockPos pos) {
        badBeds.put(pos.asLong(), tick + 1200);
        bedChecked = -1000;
    }

    // ---------- команды владельца в чате ----------

    private static final Pattern NUMBER = Pattern.compile("(\\d{1,3})");

    public void onChat(String sender, String text) {
        if (!active || p == null || level == null) return;
        if (sender.equalsIgnoreCase(mc.getUser().getName())) return;
        String want = Config.get().ownerName;
        if (want.isBlank()) {
            AbstractClientPlayer o = owner();
            if (o == null || !o.getName().getString().equalsIgnoreCase(sender)) return;
        } else if (!want.equalsIgnoreCase(sender)) {
            return;
        }
        command(sender, text);
    }

    /** Выбросить владельцу вещи по ключевому слову (дерево, камень, еда, всё). */
    private void giveItems(String t) {
        AbstractClientPlayer o = owner();
        if (o == null || p.distanceTo(o) > 8) {
            note("не могу отдать: владелец далеко");
            return;
        }
        net.minecraft.world.entity.player.Inventory inv = p.getInventory();
        int n = 0;
        for (int i = 0; i < 36; i++) {
            net.minecraft.world.item.ItemStack s = inv.getItem(i);
            if (s.isEmpty()) continue;
            boolean ok = hasAny(t, "всё", "все ", "all")
                    || (hasAny(t, "дерев", "брев", "wood", "log") && s.is(net.minecraft.tags.ItemTags.LOGS))
                    || (hasAny(t, "камен", "булыж", "stone", "cobble") && (s.is(net.minecraft.world.item.Items.COBBLESTONE) || s.is(net.minecraft.world.item.Items.COBBLED_DEEPSLATE)))
                    || (hasAny(t, "еду", "еда", "food") && Inv.isFood(s))
                    || (hasAny(t, "уголь", "coal") && s.is(net.minecraft.world.item.Items.COAL))
                    || (hasAny(t, "желез", "iron") && s.is(net.minecraft.world.item.Items.IRON_INGOT))
                    || (hasAny(t, "алмаз", "diamond") && s.is(net.minecraft.world.item.Items.DIAMOND));
            if (!ok) continue;
            net.aifriend.control.Look.at(p, o.getEyePosition(), 90.0f);
            mc.gameMode.handleInventoryMouseClick(p.inventoryMenu.containerId, Inv.menuSlot(i), 1,
                    net.minecraft.world.inventory.ClickType.THROW, p);
            n++;
        }
        note(n > 0 ? "отдал стаков: " + n : "нечего отдавать по запросу");
        talker.say(this, n > 0 ? "follow_me" : "wood_help_no_trees", true);
    }

    /** Приказ владельца словами (из чата или из окна управления). */
    public void command(String sender, String text) {
        if (!active || p == null || level == null) return;
        if (Orders.handle(this, sender, text)) return;
        String t = text.toLowerCase(Locale.ROOT);
        if (hasAny(t, "дай ", "отдай", "выброси", "give me", "drop")) {
            giveItems(t);
            return;
        }
        if (t.contains("стой") || t.contains("жди") || t.contains("stay") || t.contains("wait")) {
            setOrder(Order.STAY);
        } else if (t.contains("дерев") || t.contains("дров") || t.contains("wood") || t.contains("logs")) {
            Matcher m = NUMBER.matcher(t);
            woodTarget = m.find() ? Math.max(1, Integer.parseInt(m.group(1))) : 16;
            setOrder(Order.WOOD);
        } else if (hasAny(t, "копа", "шахт", "камен", "руд", "уголь", "желез", "алмаз", "золот", "медь", "mine", "dig", "stone", "coal", "iron", "diamond")) {
            Matcher m = NUMBER.matcher(t);
            mineKind = MineKind.parse(t);
            mineCount = m.find() ? Math.max(1, Integer.parseInt(m.group(1))) : (mineKind == MineKind.STONE ? 32 : 8);
            setOrder(Order.MINE);
        } else if (hasAny(t, "инструмент", "кирк", "топор", "tools", "pickaxe")) {
            setOrder(Order.TOOLS);
        } else if (hasAny(t, "переплав", "печк", "smelt", "furnace")) {
            setOrder(Order.SMELT);
        } else if (hasAny(t, "постро", "build", "хижин", "hut")) {
            setOrder(Order.BUILD);
        } else if (t.contains("за мной") || t.contains("иди сюда") || t.contains("follow") || t.contains("come")) {
            setOrder(Order.FOLLOW);
            talker.say(this, "follow_me", true);
        }
    }

    private static boolean hasAny(String t, String... words) {
        for (String w : words) {
            if (t.contains(w)) return true;
        }
        return false;
    }

    /** Что бот сейчас делает — для окна управления. */
    public String taskName() {
        if (current == null) return "стоит";
        return switch (current.getClass().getSimpleName()) {
            case "FleeTask" -> "убегает";
            case "FightTask" -> "дерётся";
            case "EatTask" -> "ест";
            case "SleepTask" -> "спит";
            case "ShelterTask" -> "прячется от непогоды";
            case "WoodTask" -> "рубит дерево";
            case "MineTask" -> "копает: " + mineKind.title;
            case "ToolsTask" -> "делает инструменты";
            case "SmeltTask" -> "плавит руду";
            case "BuildTask" -> "строит хижину";
            case "FollowTask" -> "идёт за владельцем";
            default -> current.getClass().getSimpleName();
        };
    }
}
