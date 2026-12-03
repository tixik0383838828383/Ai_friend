package net.aifriend.task;

import java.util.Set;
import net.aifriend.Bot;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TieredItem;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.TntBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Работа с инвентарём: еда, оружие, инструменты. Предметы перекладываются в выбранную ячейку хотбара. */
public final class Inv {
    private static final Set<Item> BAD_FOOD = Set.of(Items.ROTTEN_FLESH, Items.SPIDER_EYE, Items.PUFFERFISH,
            Items.POISONOUS_POTATO, Items.CHORUS_FRUIT, Items.ENCHANTED_GOLDEN_APPLE, Items.SUSPICIOUS_STEW);
    private static long lastClick = -100;

    private Inv() {}

    public static int menuSlot(int invIdx) {
        return invIdx < 9 ? 36 + invIdx : invIdx;
    }

    /** Делает предмет из ячейки invIdx выбранным. true — уже в руке, false — переложили, будет в руке в следующий тик. */
    public static boolean select(Bot b, int invIdx) {
        Inventory inv = b.p.getInventory();
        if (invIdx < 9) {
            inv.selected = invIdx;
            return true;
        }
        if (b.tick - lastClick >= 5) {
            lastClick = b.tick;
            b.mc.gameMode.handleInventoryMouseClick(b.p.inventoryMenu.containerId, menuSlot(invIdx), inv.selected, ClickType.SWAP, b.p);
        }
        return false;
    }

    public static boolean isFood(ItemStack s) {
        return !s.isEmpty() && s.get(DataComponents.FOOD) != null && !BAD_FOOD.contains(s.getItem());
    }

    /** Индекс лучшей еды в инвентаре или -1. */
    public static int findFood(Player p) {
        int best = -1;
        int bestNutrition = -1;
        for (int i = 0; i < 36; i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (!isFood(s)) continue;
            FoodProperties f = s.get(DataComponents.FOOD);
            if (f != null && f.nutrition() > bestNutrition) {
                bestNutrition = f.nutrition();
                best = i;
            }
        }
        return best;
    }

    public static int countLogs(Player p) {
        int n = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (s.is(ItemTags.LOGS)) n += s.getCount();
        }
        return n;
    }

    public static boolean full(Player p) {
        return p.getInventory().getFreeSlot() < 0;
    }

    public static void equipWeapon(Bot b) {
        int best = -1;
        double bestScore = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack s = b.p.getInventory().getItem(i);
            double score = 0;
            if (s.is(ItemTags.SWORDS)) score = 4;
            else if (s.is(ItemTags.AXES)) score = 3;
            if (score == 0) continue;
            if (s.getItem() instanceof TieredItem t) score += t.getTier().getAttackDamageBonus();
            if (score > bestScore) {
                bestScore = score;
                best = i;
            }
        }
        if (best >= 0) select(b, best);
    }

    public static void equipBestTool(Bot b, BlockState state) {
        int best = -1;
        float bestSpeed = 1.0f;
        for (int i = 0; i < 36; i++) {
            ItemStack s = b.p.getInventory().getItem(i);
            float sp = s.getDestroySpeed(state);
            if (sp > bestSpeed) {
                bestSpeed = sp;
                best = i;
            }
        }
        if (best >= 0) select(b, best);
    }

    /** Годится ли предмет как строительный блок: чем меньше число, тем охотнее используем; -1 — не годится. */
    public static int buildRank(ItemStack s) {
        if (s.isEmpty() || !(s.getItem() instanceof BlockItem bi)) return -1;
        Block bl = bi.getBlock();
        if (bl instanceof FallingBlock || bl instanceof EntityBlock || bl instanceof TntBlock || bl == Blocks.CRAFTING_TABLE) return -1;
        if (!bl.defaultBlockState().isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO)) return -1;
        if (s.is(Items.COBBLESTONE) || s.is(Items.COBBLED_DEEPSLATE)) return 0;
        if (s.is(ItemTags.PLANKS)) return 1;
        if (s.is(Items.DIRT)) return 2;
        if (s.is(Items.STONE)) return 3;
        if (s.is(ItemTags.LOGS)) return 6;
        return 4;
    }

    public static int buildSlot(Bot b) {
        int best = -1;
        int bestRank = Integer.MAX_VALUE;
        for (int i = 0; i < 36; i++) {
            int r = buildRank(b.p.getInventory().getItem(i));
            if (r >= 0 && r < bestRank) {
                bestRank = r;
                best = i;
            }
        }
        return best;
    }

    public static int buildCount(Bot b) {
        int n = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack s = b.p.getInventory().getItem(i);
            if (buildRank(s) >= 0) n += s.getCount();
        }
        return n;
    }
}
