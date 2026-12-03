package net.aifriend.task;

import net.aifriend.Bot;
import net.aifriend.control.Look;
import net.aifriend.control.Walker;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Один крафт «под ключ»: найти или поставить верстак, подойти, открыть, разложить, забрать, закрыть. */
public final class CraftJob {
    public enum Status { RUNNING, DONE, FAILED }

    private enum Phase { START, WALK, OPEN, WAIT_MENU, RUN, PLACE_TABLE }

    private final Crafter.Plan plan;
    private final Crafter crafter = new Crafter();
    private Phase phase = Phase.START;
    private BlockPos table;
    private long phaseStart;
    private int placeTries;
    public String failReason = "";

    public CraftJob(Crafter.Plan plan) {
        this.plan = plan;
    }

    private void go(Bot b, Phase p) {
        phase = p;
        phaseStart = b.tick;
    }

    public static BlockPos findTable(Bot b, int radius) {
        BlockPos c = b.p.blockPosition();
        BlockPos best = null;
        double bd = Double.MAX_VALUE;
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                for (int dy = -3; dy <= 3; dy++) {
                    BlockPos q = c.offset(dx, dy, dz);
                    if (!b.level.hasChunkAt(q) || !b.level.getBlockState(q).is(Blocks.CRAFTING_TABLE)) continue;
                    double d = q.distSqr(c);
                    if (d < bd) {
                        bd = d;
                        best = q;
                    }
                }
            }
        }
        return best;
    }

    public Status tick(Bot b) {
        switch (phase) {
            case START -> {
                if (!plan.needsTable()) {
                    if (!crafter.begin(b, plan, b.p.inventoryMenu)) return fail("нет ингредиентов");
                    go(b, Phase.RUN);
                } else {
                    table = findTable(b, 10);
                    if (table != null) {
                        b.walker.goTo(b, table, 3.2);
                        go(b, Phase.WALK);
                    } else if (hasTableItem(b)) {
                        go(b, Phase.PLACE_TABLE);
                    } else {
                        return fail("нет верстака");
                    }
                }
            }
            case PLACE_TABLE -> {
                int slot = slotOf(b, Items.CRAFTING_TABLE);
                if (slot < 0) return fail("нет верстака");
                if (!Inv.select(b, slot)) return Status.RUNNING;
                BlockPos here = b.p.blockPosition();
                for (Direction d : new Direction[]{Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST}) {
                    BlockPos q = here.relative(d);
                    if (b.level.getBlockState(q).canBeReplaced() && Place.at(b, q)) {
                        table = q;
                        break;
                    }
                }
                if (++placeTries > 6) return fail("не получилось поставить верстак");
                if (table != null && b.level.getBlockState(table).is(Blocks.CRAFTING_TABLE)) go(b, Phase.OPEN);
                else if (b.tick - phaseStart > 20) table = null;
            }
            case WALK -> {
                Walker.State st = b.walker.tick(b);
                if (st == Walker.State.ARRIVED) go(b, Phase.OPEN);
                else if (st == Walker.State.FAILED) return fail("не дошёл до верстака");
            }
            case OPEN -> {
                if (table == null || !b.level.getBlockState(table).is(Blocks.CRAFTING_TABLE)) {
                    go(b, Phase.START);
                    return Status.RUNNING;
                }
                Vec3 c = Vec3.atCenterOf(table);
                Look.at(b.p, c, 90.0f);
                b.mc.gameMode.useItemOn(b.p, InteractionHand.MAIN_HAND, new BlockHitResult(c, Direction.UP, table, false));
                b.p.swing(InteractionHand.MAIN_HAND);
                go(b, Phase.WAIT_MENU);
            }
            case WAIT_MENU -> {
                if (b.p.containerMenu instanceof CraftingMenu menu) {
                    if (!crafter.begin(b, plan, menu)) {
                        b.p.closeContainer();
                        return fail("нет ингредиентов");
                    }
                    go(b, Phase.RUN);
                } else if (b.tick - phaseStart > 40) {
                    go(b, ++placeTries > 3 ? Phase.START : Phase.OPEN);
                    if (placeTries > 6) return fail("верстак не открылся");
                }
            }
            case RUN -> {
                if (crafter.tick(b)) {
                    if (b.p.containerMenu != b.p.inventoryMenu) b.p.closeContainer();
                    return Status.DONE;
                }
            }
        }
        return Status.RUNNING;
    }

    private Status fail(String why) {
        failReason = why;
        return Status.FAILED;
    }

    private static boolean hasTableItem(Bot b) {
        return slotOf(b, Items.CRAFTING_TABLE) >= 0;
    }

    static int slotOf(Bot b, net.minecraft.world.item.Item item) {
        for (int i = 0; i < 36; i++) {
            if (b.p.getInventory().getItem(i).is(item)) return i;
        }
        return -1;
    }
}
