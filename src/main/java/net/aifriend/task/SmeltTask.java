package net.aifriend.task;

import java.util.Map;
import net.aifriend.Bot;
import net.aifriend.Order;
import net.aifriend.control.Look;
import net.aifriend.control.Walker;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.FurnaceMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Переплавляет сырую руду в печке: находит или ставит печь, кладёт руду и топливо, ждёт и забирает слитки. */
public final class SmeltTask implements Task {
    private enum Phase { PREP, CRAFT, PLACE, WALK, OPEN, WAIT_MENU, LOAD, WAIT, TAKE }

    private Phase phase = Phase.PREP;
    private BlockPos furnace;
    private CraftJob job;
    private long phaseStart;
    private int loaded;
    private long waitUntil;

    @Override
    public double score(Bot b) {
        return b.order == Order.SMELT ? 27 : 0;
    }

    @Override
    public void start(Bot b) {
        phase = Phase.PREP;
        furnace = null;
        loaded = 0;
        b.talker.say(b, "ab_smelt_start", true, 100, Map.of());
    }

    @Override
    public void stop(Bot b) {
        if (b.p.containerMenu != b.p.inventoryMenu) b.p.closeContainer();
    }

    private void go(Bot b, Phase p) {
        phase = p;
        phaseStart = b.tick;
    }

    private static boolean isRaw(ItemStack s) {
        return s.is(Items.RAW_IRON) || s.is(Items.RAW_GOLD) || s.is(Items.RAW_COPPER);
    }

    private static boolean isFuel(ItemStack s) {
        return s.is(ItemTags.COALS) || s.is(ItemTags.LOGS) || s.is(ItemTags.PLANKS);
    }

    private static int count(Bot b, java.util.function.Predicate<ItemStack> f) {
        int n = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack s = b.p.getInventory().getItem(i);
            if (f.test(s)) n += s.getCount();
        }
        return n;
    }

    private void fail(Bot b) {
        b.talker.say(b, "ab_smelt_fail", true, 100, Map.of());
        b.finishOrder();
    }

    private BlockPos findFurnace(Bot b) {
        BlockPos c = b.p.blockPosition();
        BlockPos best = null;
        double bd = Double.MAX_VALUE;
        for (int dx = -10; dx <= 10; dx++) {
            for (int dz = -10; dz <= 10; dz++) {
                for (int dy = -3; dy <= 3; dy++) {
                    BlockPos q = c.offset(dx, dy, dz);
                    if (b.level.hasChunkAt(q) && b.level.getBlockState(q).is(Blocks.FURNACE) && q.distSqr(c) < bd) {
                        bd = q.distSqr(c);
                        best = q;
                    }
                }
            }
        }
        return best;
    }

    @Override
    public void tick(Bot b) {
        switch (phase) {
            case PREP -> {
                int raw = count(b, SmeltTask::isRaw);
                if (raw == 0 || count(b, SmeltTask::isFuel) == 0) {
                    fail(b);
                    return;
                }
                furnace = findFurnace(b);
                if (furnace != null) {
                    b.walker.goTo(b, furnace, 3.2);
                    go(b, Phase.WALK);
                } else if (count(b, s -> s.is(Items.FURNACE)) > 0) {
                    go(b, Phase.PLACE);
                } else {
                    Crafter.Plan plan = Crafter.plan(b, s -> s.is(Items.FURNACE), 1);
                    if (plan == null) {
                        fail(b);
                        return;
                    }
                    job = new CraftJob(plan);
                    go(b, Phase.CRAFT);
                }
            }
            case CRAFT -> {
                CraftJob.Status st = job.tick(b);
                if (st == CraftJob.Status.FAILED) fail(b);
                else if (st == CraftJob.Status.DONE) go(b, Phase.PLACE);
            }
            case PLACE -> {
                int slot = CraftJob.slotOf(b, Items.FURNACE);
                if (slot < 0) {
                    fail(b);
                    return;
                }
                if (!Inv.select(b, slot)) return;
                BlockPos here = b.p.blockPosition();
                for (Direction d : new Direction[]{Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST}) {
                    BlockPos q = here.relative(d);
                    if (b.level.getBlockState(q).canBeReplaced() && Place.at(b, q)) {
                        furnace = q;
                        break;
                    }
                }
                if (furnace != null && b.level.getBlockState(furnace).is(Blocks.FURNACE)) go(b, Phase.OPEN);
                else if (b.tick - phaseStart > 120) fail(b);
            }
            case WALK -> {
                Walker.State st = b.walker.tick(b);
                if (st == Walker.State.ARRIVED) go(b, Phase.OPEN);
                else if (st == Walker.State.FAILED) fail(b);
            }
            case OPEN -> {
                Vec3 c = Vec3.atCenterOf(furnace);
                Look.at(b.p, c, 90.0f);
                b.mc.gameMode.useItemOn(b.p, InteractionHand.MAIN_HAND, new BlockHitResult(c, Direction.UP, furnace, false));
                b.p.swing(InteractionHand.MAIN_HAND);
                go(b, Phase.WAIT_MENU);
            }
            case WAIT_MENU -> {
                if (b.p.containerMenu instanceof FurnaceMenu) go(b, Phase.LOAD);
                else if (b.tick - phaseStart > 40) go(b, Phase.OPEN);
                if (b.tick - phaseStart > 200) fail(b);
            }
            case LOAD -> {
                // шифт-клик по руде кладёт её во вход печи, по топливу — в топливо; по одному клику за тик
                FurnaceMenu menu = (FurnaceMenu) b.p.containerMenu;
                if (b.tick % 2 != 0) return;
                for (Slot s : menu.slots) {
                    if (s.container != b.p.getInventory() || !s.hasItem()) continue;
                    ItemStack st = s.getItem();
                    boolean raw = isRaw(st);
                    boolean fuel = st.is(ItemTags.COALS) || (loaded >= 1 && !raw && st.is(ItemTags.LOGS));
                    if (!raw && !fuel) continue;
                    if (menu.getSlot(raw ? 0 : 1).hasItem() && !menu.getSlot(raw ? 0 : 1).getItem().is(st.getItem())) continue;
                    b.mc.gameMode.handleInventoryMouseClick(menu.containerId, s.index, 0, ClickType.QUICK_MOVE, b.p);
                    loaded++;
                    if (loaded > 12) break;
                    return;
                }
                int rawAll = menu.getSlot(0).getItem().getCount();
                waitUntil = b.tick + Math.max(1, rawAll) * 210L + 40;
                go(b, Phase.WAIT);
            }
            case WAIT -> {
                FurnaceMenu menu = b.p.containerMenu instanceof FurnaceMenu m ? m : null;
                if (menu == null) {
                    go(b, Phase.OPEN);
                    return;
                }
                if (menu.getSlot(2).hasItem() && b.tick % 20 == 0) {
                    b.mc.gameMode.handleInventoryMouseClick(menu.containerId, 2, 0, ClickType.QUICK_MOVE, b.p);
                }
                if (!menu.getSlot(0).hasItem() && !menu.getSlot(2).hasItem()) go(b, Phase.TAKE);
                else if (b.tick > waitUntil) go(b, Phase.TAKE);
            }
            case TAKE -> {
                if (b.p.containerMenu != b.p.inventoryMenu) b.p.closeContainer();
                b.talker.say(b, "ab_smelt_done", true, 100, Map.of());
                b.finishOrder();
            }
        }
    }
}
