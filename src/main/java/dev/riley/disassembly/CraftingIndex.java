package dev.riley.disassembly;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Server thread only. The manager replaces its immutable recipe collection on reload. */
final class CraftingIndex {
    record Choice(ResourceLocation id, int count, List<ItemStack> materials, boolean allowExtraData) {}
    private static final Comparator<ItemStack> REPRESENTATIVE = Comparator
            .comparingInt(CraftingIndex::rank)
            .thenComparing(stack -> BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
    private static CraftingIndex current;
    final Object generation = new Object();
    private final Collection<RecipeHolder<?>> source;
    private final Map<Item, List<RecipeHolder<CraftingRecipe>>> crafting = new HashMap<>();
    private final Map<Item, List<Choice>> choices = new HashMap<>();
    private final Set<Item> disabled = new HashSet<>();

    private CraftingIndex(Level level, Collection<RecipeHolder<?>> source) {
        this.source = source;
        for (var holder : level.getRecipeManager().getAllRecipesFor(Disassembly.RECOVERY.get())) {
            RecoveryRecipe entry = holder.value();
            if (entry.disabled()) disabled.add(entry.input());
            else choices.computeIfAbsent(entry.input(), key -> new ArrayList<>())
                    .add(new Choice(holder.id(), entry.count(), entry.results(), entry.allowExtraData()));
        }
        choices.values().forEach(list -> list.sort(Comparator.comparing(c -> c.id().toString())));
        for (var holder : level.getRecipeManager().getAllRecipesFor(RecipeType.CRAFTING)) {
            try {
                ItemStack output = holder.value().getResultItem(level.registryAccess());
                if (!output.isEmpty()) crafting.computeIfAbsent(output.getItem(), key -> new ArrayList<>()).add(holder);
            } catch (RuntimeException exception) {
                Disassembly.LOGGER.warn("Cannot determine the output of {}. Skipping it.", holder.id(), exception);
            }
        }
    }

    static CraftingIndex get(Level level) {
        var source = level.getRecipeManager().getOrderedRecipes();
        if (current == null || current.source != source) current = new CraftingIndex(level, source);
        return current;
    }

    static void clear() { current = null; }
    boolean disabled(Item item) { return disabled.contains(item); }
    boolean hasCraftingRecipe(Item item) { return crafting.containsKey(item); }

    List<Choice> choices(Level level, Item item) {
        return choices.computeIfAbsent(item, key -> {
            List<Choice> list = new ArrayList<>();
            for (var holder : crafting.getOrDefault(key, List.of())) {
                try {
                    Choice choice = infer(level, holder);
                    if (choice != null) list.add(choice);
                } catch (RuntimeException exception) {
                    Disassembly.LOGGER.warn("Cannot safely reverse {}. Skipping it.", holder.id(), exception);
                }
            }
            // Prefer the standard recipe (e.g. stick before stick_from_bamboo).
            list.sort(Comparator.<Choice>comparingInt(c -> c.id().equals(BuiltInRegistries.ITEM.getKey(item)) ? 0 : 1)
                    .thenComparing(c -> c.id().toString()));
            return List.copyOf(list);
        });
    }

    private static Choice infer(Level level, RecipeHolder<CraftingRecipe> holder) {
        CraftingRecipe recipe = holder.value();
        // An overriding assemble(), matches() or remaining-items implementation can be dynamic.
        if (recipe.getClass() != ShapedRecipe.class && recipe.getClass() != ShapelessRecipe.class) return null;
        if (recipe.isSpecial() || recipe.isIncomplete() || !recipe.canCraftInDimensions(3, 3)) return null;
        ItemStack output = recipe.getResultItem(level.registryAccess());
        if (output.getCount() > output.getMaxStackSize() || !output.getComponentsPatch().isEmpty()) return null;
        List<Ingredient> ingredients = recipe.getIngredients();
        if (ingredients.isEmpty() || ingredients.size() > 9) return null;
        List<ItemStack> grid = new ArrayList<>();
        for (Ingredient ingredient : ingredients) {
            if (ingredient.isEmpty()) {
                grid.add(ItemStack.EMPTY);
                continue;
            }
            // NeoForge rewrites e.g. the shulker recipe as wooden chests minus trapped chests.
            // A simple ingredient still enumerates all accepted items, including set operations.
            if (!ingredient.isSimple()) return null;
            var representative = Arrays.stream(ingredient.getItems())
                    .filter(stack -> !stack.isEmpty() && stack.getComponentsPatch().isEmpty())
                    .filter(stack -> stack.isItemEnabled(level.enabledFeatures()) && ingredient.test(stack))
                    .min(REPRESENTATIVE);
            if (representative.isEmpty()) return null;
            grid.add(representative.get().copyWithCount(1));
        }
        int width = recipe instanceof ShapedRecipe shaped ? shaped.getWidth() : Math.min(3, grid.size());
        while (grid.size() % width != 0) grid.add(ItemStack.EMPTY);
        CraftingInput input = CraftingInput.of(width, grid.size() / width, grid);
        if (!recipe.matches(input, level) || !ItemStack.matches(recipe.assemble(input, level.registryAccess()), output)) return null;
        var remainders = recipe.getRemainingItems(input);
        List<ItemStack> materials = new ArrayList<>();
        for (int i = 0; i < input.size(); i++) {
            if (!input.getItem(i).isEmpty() && remainders.get(i).isEmpty()) materials.add(input.getItem(i));
        }
        return new Choice(holder.id(), output.getCount(), List.copyOf(materials), false);
    }

    private static int rank(ItemStack stack) {
        if (stack.is(Items.OAK_PLANKS) || stack.is(Items.OAK_LOG) || stack.is(Items.COBBLESTONE)) return 0;
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace().equals("minecraft") ? 1 : 2;
    }
}
