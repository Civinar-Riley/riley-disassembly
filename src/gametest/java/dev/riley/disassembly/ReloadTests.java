package dev.riley.disassembly;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeHolder;

import java.util.ArrayList;
import java.util.List;

import static dev.riley.disassembly.TestRig.require;
import static dev.riley.disassembly.TableInventory.*;

@GameTestHolder(Disassembly.ID)
@PrefixGameTestTemplate(false)
public final class ReloadTests {
    /** Entire substitution is synchronous and restored before the tick returns. */
    @GameTest(template = "empty", templateNamespace = Disassembly.ID, batch = "recipe_reload")
    public static void recipeManagerChangesInvalidateWork(GameTestHelper helper) {
        var r = new TestRig(helper);
        var manager = r.level.getRecipeManager();
        var snapshot = List.copyOf(manager.getOrderedRecipes());
        var id = Disassembly.id("test_custom");
        var without = snapshot.stream().filter(h -> !h.id().equals(id)).toList();
        try {
            r.set(0, Items.AMETHYST_SHARD, 2);
            r.manual();
            r.step(35);
            require(r.table.progress() == 35, "fixture did not start");
            var replacement = new ArrayList<RecipeHolder<?>>(without);
            replacement.add(new RecipeHolder<>(id, new RecoveryRecipe(Items.AMETHYST_SHARD, 2,
                    List.of(new ItemStack(Items.COAL)), false, false)));
            manager.replaceRecipes(replacement);
            r.step(5);
            require(r.table.remaining() == 0 && r.table.progress() == 0 && r.wear() == 0, "stale output committed");
            r.stack(0, Items.AMETHYST_SHARD, 2);
            require(r.plan().materials().getFirst().is(Items.COAL), "same ID replacement not reflected");
            manager.replaceRecipes(without);
            r.status(Status.NO_RECIPE);
            var forbidden = new ArrayList<RecipeHolder<?>>(without);
            forbidden.add(new RecipeHolder<>(id, new RecoveryRecipe(Items.AMETHYST_SHARD, 1, List.of(), true, false)));
            manager.replaceRecipes(forbidden);
            r.status(Status.DISABLED);
        } finally {
            manager.replaceRecipes(snapshot);
        }
        r.manual();
        r.step(40);
        r.output(Items.FLINT, 3);
        r.success();
    }
}
