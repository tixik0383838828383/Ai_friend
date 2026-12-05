package net.aifriend.task;

import java.util.Map;
import net.aifriend.Bot;
import net.aifriend.Order;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Делает себе инструменты: топор, кирку, меч — из лучшего доступного материала (железо, камень, дерево).
 * Сам перерабатывает брёвна в доски и палки, делает и ставит верстак.
 */
public final class ToolsTask implements Task {
    private enum Goal {
        AXE(ItemTags.AXES, 3, 2, Items.WOODEN_AXE, Items.STONE_AXE, Items.IRON_AXE),
        PICKAXE(ItemTags.PICKAXES, 3, 2, Items.WOODEN_PICKAXE, Items.STONE_PICKAXE, Items.IRON_PICKAXE),
        SWORD(ItemTags.SWORDS, 2, 1, Items.WOODEN_SWORD, Items.STONE_SWORD, Items.IRON_SWORD);

        final net.minecraft.tags.TagKey<Item> tag;
        final int material;
        final int sticks;
        final Item[] byTier;

        Goal(net.minecraft.tags.TagKey<Item> tag, int material, int sticks, Item... byTier) {
            this.tag = tag;
            this.material = material;
            this.sticks = sticks;
            this.byTier = byTier;
        }
    }

    private CraftJob job;
    private int steps;

    @Override
    public double score(Bot b) {
        return b.order == Order.TOOLS ? 28 : 0;
    }

    @Override
    public void start(Bot b) {
        job = null;
        steps = 0;
        b.talker.say(b, "ab_tools_start", true, 100, Map.of());
    }

    @Override
    public void stop(Bot b) {
        if (b.p.containerMenu != b.p.inventoryMenu) b.p.closeContainer();
        job = null;
    }

    private static int rank(ItemStack s) {
        String p = BuiltInRegistries.ITEM.getKey(s.getItem()).getPath();
        if (p.startsWith("wooden_") || p.startsWith("golden_")) return 1;
        if (p.startsWith("stone_")) return 2;
        if (p.startsWith("iron_")) return 3;
        if (p.startsWith("diamond_")) return 4;
        if (p.startsWith("netherite_")) return 5;
        return 0;
    }

    private static int bestHave(Bot b, Goal g) {
        int best = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack s = b.p.getInventory().getItem(i);
            if (s.is(g.tag)) best = Math.max(best, rank(s));
        }
        return best;
    }

    private static int count(Bot b, java.util.function.Predicate<ItemStack> f) {
        int n = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack s = b.p.getInventory().getItem(i);
            if (f.test(s)) n += s.getCount();
        }
        return n;
    }

    private void done(Bot b, boolean ok, String line) {
        b.talker.say(b, line, true, 100, Map.of());
        b.finishOrder();
    }

    @Override
    public void tick(Bot b) {
        if (job != null) {
            CraftJob.Status st = job.tick(b);
            if (st == CraftJob.Status.RUNNING) return;
            boolean failed = st == CraftJob.Status.FAILED;
            job = null;
            if (failed) {
                done(b, false, "ab_tools_fail");
                return;
            }
            steps++;
        }
        if (steps > 30) {
            done(b, false, "ab_tools_fail");
            return;
        }
        Goal goal = null;
        int tier = 1;
        int ingots = count(b, s -> s.is(Items.IRON_INGOT));
        int cobble = count(b, s -> s.is(Items.COBBLESTONE) || s.is(Items.COBBLED_DEEPSLATE));
        for (Goal g : Goal.values()) {
            int want = ingots >= g.material ? 3 : cobble >= g.material ? 2 : 1;
            if (bestHave(b, g) < want) {
                goal = g;
                tier = want;
                break;
            }
        }
        if (goal == null) {
            done(b, true, "ab_tools_done");
            return;
        }

        int planks = count(b, s -> s.is(ItemTags.PLANKS));
        int sticks = count(b, s -> s.is(Items.STICK));
        boolean tableNear = CraftJob.findTable(b, 10) != null || count(b, s -> s.is(Items.CRAFTING_TABLE)) > 0;
        int desired = (sticks < goal.sticks ? 2 : 0) + (tableNear ? 0 : 4) + (tier == 1 ? goal.material : 0);

        Crafter.Plan plan;
        if (planks < desired) {
            plan = Crafter.plan(b, s -> s.is(ItemTags.PLANKS), (desired - planks + 3) / 4);
        } else if (sticks < goal.sticks) {
            plan = Crafter.plan(b, s -> s.is(Items.STICK), 1);
        } else if (!tableNear) {
            plan = Crafter.plan(b, s -> s.is(Items.CRAFTING_TABLE), 1);
        } else {
            Item target = goal.byTier[tier - 1];
            plan = Crafter.plan(b, s -> s.is(target), 1);
        }
        if (plan == null) {
            if (!b.gatherTried && Inv.countLogs(b.p) == 0) { // нет дерева — сначала добудем, потом вернёмся
                b.gatherTried = true;
                b.woodTarget = 8;
                b.chain(Order.WOOD, Order.TOOLS);
                b.talker.say(b, "wood_help_start", true);
                return;
            }
            done(b, false, "ab_tools_fail"); // нечего крафтить: нет брёвен/материала
            return;
        }
        job = new CraftJob(plan);
    }
}
