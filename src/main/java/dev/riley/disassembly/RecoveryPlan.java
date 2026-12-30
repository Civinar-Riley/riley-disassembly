package dev.riley.disassembly;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/** A single batch. No stack here aliases a slot that may subsequently be consumed. */
record RecoveryPlan(ResourceLocation id, int index, int choices, int count, int books,
                    List<ItemStack> materials, ItemStack extra, Status status) {
    static RecoveryPlan blocked(Status reason) {
        return new RecoveryPlan(null, 0, 0, 0, 0, List.of(), ItemStack.EMPTY, reason);
    }

    boolean valid() { return status == Status.READY; }
    boolean partial(ItemStack stack) { return valid() && stack.getCount() < count; }

    Packing preview() {
        Packing output = new Packing();
        if (valid() && !output.add(this)) throw new IllegalStateException("Unvalidated output size");
        return output;
    }
}
