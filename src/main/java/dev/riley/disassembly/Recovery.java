package dev.riley.disassembly;

import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ChargedProjectiles;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.capabilities.Capabilities;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Pure planning. The table handles resource checks, timers and the final commit. */
final class Recovery {
    private static final TagKey<Item> BLOCKED = TagKey.create(Registries.ITEM, Disassembly.id("blacklist"));
    private static final ResourceLocation STRIP = Disassembly.id("extract_enchantments");
    private static final ResourceLocation SPLIT = Disassembly.id("split_book");

    static RecoveryPlan plan(Level level, ItemStack stack, ResourceLocation preferred) {
        if (stack.isEmpty()) return RecoveryPlan.blocked(Status.EMPTY);
        var index = CraftingIndex.get(level);
        if (stack.is(BLOCKED) || index.disabled(stack.getItem())) return RecoveryPlan.blocked(Status.DISABLED);
        List<CraftingIndex.Choice> choices = index.choices(level, stack.getItem());
        int selected = 0;
        for (int i = 0; i < choices.size(); i++) {
            if (choices.get(i).id().equals(preferred)) selected = i;
        }
        var choice = choices.isEmpty() ? null : choices.get(selected);
        Status protection = protection(stack.copyWithCount(1), choice != null && choice.allowExtraData());
        if (protection != Status.READY) return RecoveryPlan.blocked(protection);

        ItemEnchantments enchants = stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);
        ItemEnchantments stored = stack.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY);
        if (stack.is(Items.ENCHANTED_BOOK)) {
            if (!enchants.isEmpty()) return RecoveryPlan.blocked(Status.EXTRA_DATA);
            return split(stored);
        }
        if (!stored.isEmpty()) return RecoveryPlan.blocked(Status.EXTRA_DATA);
        if (choice == null && index.hasCraftingRecipe(stack.getItem())) return RecoveryPlan.blocked(Status.DYNAMIC);
        if (choice == null && enchants.isEmpty()) return RecoveryPlan.blocked(Status.NO_RECIPE);

        int count = choice == null ? 1 : choice.count();
        if (!enchants.isEmpty() && count > 1) return RecoveryPlan.blocked(Status.EXTRA_DATA);
        List<ItemStack> materials = choice == null ? List.of() : scaled(choice.materials(), stack);
        if (materials.isEmpty() && enchants.isEmpty()) {
            return new RecoveryPlan(choice.id(), selected, choices.size(), count, 0, List.of(), ItemStack.EMPTY, Status.WORN_OUT);
        }
        if (materials.isEmpty()) {
            ItemStack stripped = stack.copyWithCount(1);
            stripped.set(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);
            materials = List.of(stripped);
        }
        ItemStack extra = enchants.isEmpty() ? ItemStack.EMPTY : book(enchants);
        RecoveryPlan result = new RecoveryPlan(choice == null ? STRIP : choice.id(), selected, Math.max(1, choices.size()),
                count, enchants.isEmpty() ? 0 : 1, materials, extra, Status.READY);
        return new Packing().add(result) ? result : RecoveryPlan.blocked(Status.TOO_MANY);
    }

    private static RecoveryPlan split(ItemEnchantments stored) {
        if (stored.size() <= 1) return RecoveryPlan.blocked(Status.SINGLE_ENCHANTMENT);
        if (stored.size() > Packing.SIZE) return RecoveryPlan.blocked(Status.TOO_MANY);
        List<ItemStack> books = new ArrayList<>();
        for (Holder<Enchantment> enchantment : stored.keySet().stream().sorted(Comparator.comparing(Holder::getRegisteredName)).toList()) {
            var one = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
            one.set(enchantment, stored.getLevel(enchantment));
            books.add(book(one.toImmutable()));
        }
        return new RecoveryPlan(SPLIT, 0, 1, 1, books.size() - 1, books, ItemStack.EMPTY, Status.READY);
    }

    private static ItemStack book(ItemEnchantments enchants) {
        var result = new ItemStack(Items.ENCHANTED_BOOK);
        result.set(DataComponents.STORED_ENCHANTMENTS, enchants);
        return result;
    }

    private static List<ItemStack> scaled(List<ItemStack> ingredients, ItemStack input) {
        // Group equal ingredients before rounding, or even slightly damaged armor would yield nothing.
        List<ItemStack> totals = new ArrayList<>();
        for (ItemStack stack : ingredients) {
            var match = totals.stream().filter(other -> ItemStack.isSameItemSameComponents(other, stack)).findFirst();
            if (match.isPresent()) match.get().grow(stack.getCount());
            else totals.add(stack.copy());
        }
        if (input.isDamageableItem()) {
            int max = input.getMaxDamage();
            int left = Math.max(0, max - input.getDamageValue());
            for (var stack : totals) stack.setCount((int) ((long) stack.getCount() * left / max));
            totals.removeIf(ItemStack::isEmpty);
        }
        return totals;
    }

    private static Status protection(ItemStack stack, boolean allowExtraData) {
        if (stack.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).nonEmptyItems().iterator().hasNext()
                || !stack.getOrDefault(DataComponents.BUNDLE_CONTENTS, BundleContents.EMPTY).isEmpty()
                || !stack.getOrDefault(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.EMPTY).isEmpty()
                || !stack.getOrDefault(DataComponents.BEES, List.of()).isEmpty()) return Status.CONTAINER;
        if (stack.has(DataComponents.CONTAINER_LOOT) || stack.has(DataComponents.BLOCK_ENTITY_DATA)
                || stack.has(DataComponents.BUCKET_ENTITY_DATA) || stack.has(DataComponents.ENTITY_DATA)) return Status.UNKNOWN_CONTAINER;
        try {
            var items = stack.getCapability(Capabilities.ItemHandler.ITEM);
            if (items != null) {
                for (int i = 0; i < items.getSlots(); i++) if (!items.getStackInSlot(i).isEmpty()) return Status.CONTAINER;
                if (!stack.has(DataComponents.CONTAINER) && !allowExtraData) return Status.UNKNOWN_CONTAINER;
            }
            var fluids = stack.getCapability(Capabilities.FluidHandler.ITEM);
            if (fluids != null) {
                for (int i = 0; i < fluids.getTanks(); i++) if (!fluids.getFluidInTank(i).isEmpty()) return Status.CONTAINER;
                if (!allowExtraData && !stack.is(Items.BUCKET)) return Status.UNKNOWN_CONTAINER;
            }
            var energy = stack.getCapability(Capabilities.EnergyStorage.ITEM);
            if (energy != null && energy.getEnergyStored() > 0) return Status.CONTAINER;
        } catch (RuntimeException exception) {
            Disassembly.LOGGER.debug("Could not inspect the contents of {}", stack.getItem(), exception);
            return Status.UNKNOWN_CONTAINER;
        }
        if (!allowExtraData && !stack.getComponentsPatch().forget(type -> type == DataComponents.DAMAGE
                || type == DataComponents.ENCHANTMENTS || type == DataComponents.STORED_ENCHANTMENTS
                || type == DataComponents.REPAIR_COST || type == DataComponents.CONTAINER
                || type == DataComponents.BUNDLE_CONTENTS || type == DataComponents.CHARGED_PROJECTILES).isEmpty()) {
            return Status.EXTRA_DATA;
        }
        return Status.READY;
    }
}
