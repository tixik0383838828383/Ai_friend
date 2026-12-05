package net.aifriend.task;

import java.util.function.Predicate;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Что копаем. Для камня считаем булыжник в инвентаре, для руд — сколько блоков добыто. */
public enum MineKind {
    STONE("камень", s -> s.is(Blocks.STONE) || s.is(Blocks.DEEPSLATE) || s.is(Blocks.COBBLESTONE)),
    COAL("уголь", s -> s.is(BlockTags.COAL_ORES)),
    IRON("железо", s -> s.is(BlockTags.IRON_ORES)),
    COPPER("медь", s -> s.is(BlockTags.COPPER_ORES)),
    GOLD("золото", s -> s.is(BlockTags.GOLD_ORES)),
    DIAMOND("алмазы", s -> s.is(BlockTags.DIAMOND_ORES)),
    REDSTONE("редстоун", s -> s.is(BlockTags.REDSTONE_ORES)),
    LAPIS("лазурит", s -> s.is(BlockTags.LAPIS_ORES)),
    EMERALD("изумруды", s -> s.is(BlockTags.EMERALD_ORES));

    public final String title;
    private final Predicate<BlockState> match;

    MineKind(String title, Predicate<BlockState> match) {
        this.title = title;
        this.match = match;
    }

    /** Примерная высота, где руды больше всего. */
    public int idealY() {
        return switch (this) {
            case COAL -> 45;
            case IRON -> 16;
            case COPPER -> 40;
            case GOLD -> -16;
            case DIAMOND, REDSTONE -> -54;
            case LAPIS -> 0;
            case EMERALD -> 100;
            default -> 60;
        };
    }

    public boolean matches(BlockState s) {
        return match.test(s);
    }

    /** Из слов в приказе: «копай железо 10». */
    public static MineKind parse(String t) {
        if (t.contains("уголь") || t.contains("угл") || t.contains("coal")) return COAL;
        if (t.contains("желез") || t.contains("iron")) return IRON;
        if (t.contains("мед") || t.contains("copper")) return COPPER;
        if (t.contains("золот") || t.contains("gold")) return GOLD;
        if (t.contains("алмаз") || t.contains("diamond")) return DIAMOND;
        if (t.contains("редстоун") || t.contains("redstone")) return REDSTONE;
        if (t.contains("лазур") || t.contains("lapis")) return LAPIS;
        if (t.contains("изумруд") || t.contains("emerald")) return EMERALD;
        return STONE;
    }
}
