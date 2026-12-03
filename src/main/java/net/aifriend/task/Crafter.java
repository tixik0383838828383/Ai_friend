package net.aifriend.task;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.function.Predicate;
import net.aifriend.Bot;
import net.minecraft.core.RegistryAccess;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapelessRecipe;

/**
 * Крафт обычными кликами по меню (работает на любом сервере, не требует открытой книги рецептов):
 * берёт ингредиент, раскладывает по сетке правой кнопкой, забирает результат шифт-кликом.
 */
public final class Crafter {
    public record Plan(RecipeHolder<CraftingRecipe> recipe, int crafts, boolean needsTable) {}

    private record Click(int slot, int button, ClickType type) {}

    private final Deque<Click> queue = new ArrayDeque<>();
    private int containerId;

    // ---------- планирование ----------

    public static Plan plan(Bot b, Predicate<ItemStack> result, int want) {
        RegistryAccess ra = b.level.registryAccess();
        for (RecipeHolder<CraftingRecipe> h : b.level.getRecipeManager().getAllRecipesFor(RecipeType.CRAFTING)) {
            CraftingRecipe r = h.value();
            if (!(r instanceof ShapedRecipe) && !(r instanceof ShapelessRecipe)) continue;
            ItemStack res = r.getResultItem(ra);
            if (res.isEmpty() || !result.test(res)) continue;
            for (int k = Math.min(want, 16); k >= 1; k--) {
                if (assign(b, r, k) != null) return new Plan(h, k, isBig(r));
            }
        }
        return null;
    }

    private static boolean isBig(CraftingRecipe r) {
        if (r instanceof ShapedRecipe s) return s.getWidth() > 2 || s.getHeight() > 2;
        int n = 0;
        for (Ingredient i : r.getIngredients()) if (!i.isEmpty()) n++;
        return n > 4;
    }

    /** Для каждого непустого ингредиента — индекс ячейки инвентаря, откуда брать k штук; null, если не хватает. */
    private static int[] assign(Bot b, CraftingRecipe r, int k) {
        List<Ingredient> ing = r.getIngredients();
        int[] avail = new int[36];
        for (int i = 0; i < 36; i++) avail[i] = b.p.getInventory().getItem(i).getCount();
        int[] src = new int[ing.size()];
        for (int i = 0; i < ing.size(); i++) {
            src[i] = -1;
            if (ing.get(i).isEmpty()) continue;
            for (int s = 0; s < 36; s++) {
                ItemStack st = b.p.getInventory().getItem(s);
                if (avail[s] >= k && !st.isEmpty() && ing.get(i).test(st)) {
                    src[i] = s;
                    avail[s] -= k;
                    break;
                }
            }
            if (src[i] < 0) return null;
        }
        return src;
    }

    // ---------- выполнение ----------

    /** Готовит очередь кликов для открытого меню (инвентарь 2x2 или верстак 3x3). */
    public boolean begin(Bot b, Plan plan, AbstractContainerMenu menu) {
        CraftingRecipe r = plan.recipe().value();
        int[] src = assign(b, r, plan.crafts());
        if (src == null) return false;
        boolean table = menu instanceof CraftingMenu;
        int gridW = table ? 3 : 2;
        containerId = menu.containerId;
        queue.clear();
        int rw = r instanceof ShapedRecipe s ? s.getWidth() : 0;
        int seq = 0;
        for (int i = 0; i < src.length; i++) {
            if (src[i] < 0) continue;
            int menuSlot = menuSlotOf(menu, b, src[i]);
            if (menuSlot < 0) return false;
            int grid;
            if (r instanceof ShapedRecipe) grid = 1 + (i / rw) * gridW + (i % rw);
            else grid = 1 + seq;
            seq++;
            queue.add(new Click(menuSlot, 0, ClickType.PICKUP));
            for (int n = 0; n < plan.crafts(); n++) queue.add(new Click(grid, 1, ClickType.PICKUP));
            queue.add(new Click(menuSlot, 0, ClickType.PICKUP));
        }
        queue.add(new Click(0, 0, ClickType.QUICK_MOVE));
        return true;
    }

    private static int menuSlotOf(AbstractContainerMenu menu, Bot b, int invIdx) {
        for (Slot s : menu.slots) {
            if (s.container == b.p.getInventory() && s.getContainerSlot() == invIdx) return s.index;
        }
        return -1;
    }

    /** Один клик за тик. true — очередь закончилась. */
    public boolean tick(Bot b) {
        Click c = queue.poll();
        if (c == null) return true;
        b.mc.gameMode.handleInventoryMouseClick(containerId, c.slot(), c.button(), c.type(), b.p);
        return queue.isEmpty();
    }

    public boolean idle() {
        return queue.isEmpty();
    }
}
