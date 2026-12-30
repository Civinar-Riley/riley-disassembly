package dev.riley.disassembly;

import net.minecraft.core.Direction;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.wrapper.InvWrapper;

/** Actual inventory only. Neither the preview nor the player's bag is reachable from a port. */
final class TableInventory extends SimpleContainer {
    static final int INPUTS = 3;
    static final int WHEEL = 3;
    static final int BOOKS = 4;
    static final int FUEL = 5;
    static final int OUTPUT = 6;
    static final int SIZE = OUTPUT + Packing.SIZE;
    private final InvWrapper wrapper = new InvWrapper(this);
    private final Port top = new Port(0, INPUTS);
    private final Port side = new Port(WHEEL, 3);
    private final Port bottom = new Port(OUTPUT, Packing.SIZE);

    TableInventory() { super(SIZE); }

    static int burnTime(ItemStack stack) {
        return stack.isEmpty() ? 0 : Math.max(0, stack.getBurnTime(RecipeType.SMELTING));
    }

    @Override
    public boolean canPlaceItem(int slot, ItemStack stack) {
        return switch (slot) {
            case 0, 1, 2 -> true;
            case WHEEL -> Wheel.of(stack) != Wheel.EMPTY;
            case BOOKS -> stack.is(Items.BOOK) && stack.getComponentsPatch().isEmpty();
            case FUEL -> burnTime(stack) > 0;
            default -> false;
        };
    }

    IItemHandler port(Direction direction) {
        if (direction == null) return null;
        return switch (direction) {
            case UP -> top;
            case DOWN -> bottom;
            default -> side;
        };
    }

    private final class Port implements IItemHandler {
        private final int first;
        private final int size;

        private Port(int first, int size) {
            this.first = first;
            this.size = size;
        }

        private void check(int slot) { java.util.Objects.checkIndex(slot, size); }
        @Override public int getSlots() { return size; }
        @Override public int getSlotLimit(int slot) { check(slot); return first + slot == WHEEL ? 1 : getMaxStackSize(); }
        @Override public ItemStack getStackInSlot(int slot) { check(slot); return getItem(first + slot); }
        @Override public boolean isItemValid(int slot, ItemStack stack) { check(slot); return canPlaceItem(first + slot, stack); }

        @Override
        public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            check(slot);
            if (first == OUTPUT || stack.isEmpty()) return stack;
            // Top hoppers should complete a partial batch even if an earlier slot has become empty.
            if (first == 0 && getItem(slot).isEmpty()) {
                for (int i = 0; i < INPUTS; i++) {
                    var other = getItem(i);
                    if (ItemStack.isSameItemSameComponents(other, stack) && other.getCount() < other.getMaxStackSize()) return stack;
                }
            }
            return wrapper.insertItem(first + slot, stack, simulate);
        }

        @Override
        public ItemStack extractItem(int slot, int amount, boolean simulate) {
            check(slot);
            if (first != OUTPUT || amount <= 0) return ItemStack.EMPTY;
            return wrapper.extractItem(first + slot, amount, simulate);
        }
    }
}
