package dev.riley.disassembly;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.Level;

import java.util.List;

/** A data pack entry replaces inferred crafting choices for a particular item. */
public record RecoveryRecipe(Item input, int count, List<ItemStack> results, boolean disabled, boolean allowExtraData)
        implements Recipe<SingleRecipeInput> {
    @Override public boolean matches(SingleRecipeInput in, Level level) {
        return !disabled && in.item().is(input) && in.item().getCount() >= count;
    }
    @Override public ItemStack assemble(SingleRecipeInput in, HolderLookup.Provider registries) { return getResultItem(registries).copy(); }
    @Override public boolean canCraftInDimensions(int width, int height) { return width * height >= 1; }
    @Override public ItemStack getResultItem(HolderLookup.Provider registries) { return results.isEmpty() ? ItemStack.EMPTY : results.getFirst(); }
    @Override public boolean isSpecial() { return true; }
    @Override public boolean isIncomplete() { return false; }
    @Override public RecipeSerializer<?> getSerializer() { return Disassembly.SERIALIZER.get(); }
    @Override public RecipeType<?> getType() { return Disassembly.RECOVERY.get(); }

    private DataResult<RecoveryRecipe> validate() {
        if (input == Items.AIR || count > input.getDefaultInstance().getMaxStackSize()) {
            return DataResult.error(() -> "Invalid input or batch size");
        }
        if (results.isEmpty() != disabled || results.size() > Packing.SIZE) {
            return DataResult.error(() -> "Expected 1–10 results, or no results and disabled=true");
        }
        return DataResult.success(this);
    }

    public static final class Serializer implements RecipeSerializer<RecoveryRecipe> {
        private static final MapCodec<RecoveryRecipe> CODEC = RecordCodecBuilder.<RecoveryRecipe>mapCodec(instance -> instance.group(
                BuiltInRegistries.ITEM.byNameCodec().fieldOf("input").forGetter(RecoveryRecipe::input),
                Codec.intRange(1, 99).optionalFieldOf("count", 1).forGetter(RecoveryRecipe::count),
                ItemStack.STRICT_CODEC.listOf().optionalFieldOf("results", List.of()).forGetter(RecoveryRecipe::results),
                Codec.BOOL.optionalFieldOf("disabled", false).forGetter(RecoveryRecipe::disabled),
                Codec.BOOL.optionalFieldOf("allow_extra_data", false).forGetter(RecoveryRecipe::allowExtraData)
        ).apply(instance, RecoveryRecipe::new)).validate(RecoveryRecipe::validate);
        private static final StreamCodec<RegistryFriendlyByteBuf, RecoveryRecipe> STREAM = ByteBufCodecs.fromCodecWithRegistries(CODEC.codec());
        @Override public MapCodec<RecoveryRecipe> codec() { return CODEC; }
        @Override public StreamCodec<RegistryFriendlyByteBuf, RecoveryRecipe> streamCodec() { return STREAM; }
    }
}
