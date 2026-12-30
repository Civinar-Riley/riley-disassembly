package dev.riley.disassembly;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.advancements.critereon.ContextAwarePredicate;
import net.minecraft.advancements.critereon.EntityPredicate;
import net.minecraft.advancements.critereon.ItemPredicate;
import net.minecraft.advancements.critereon.MinMaxBounds;
import net.minecraft.advancements.critereon.SimpleCriterionTrigger;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.Optional;

/** Matches one committed batch, using the wheel before wear and only this batch's products. */
final class DisassemblyTrigger extends SimpleCriterionTrigger<DisassemblyTrigger.Instance> {
    @Override public Codec<Instance> codec() { return Instance.CODEC; }

    void trigger(ServerPlayer player, ItemStack input, RecoveryPlan plan, ItemStack wheel, boolean automatic, int batches) {
        trigger(player, rule -> rule.matches(input, plan, wheel, automatic, batches));
    }

    record Instance(Optional<ContextAwarePredicate> player, Optional<ItemPredicate> input,
                    Optional<ItemPredicate> output, Optional<ItemPredicate> wheel,
                    Optional<Boolean> automatic, MinMaxBounds.Ints batches) implements SimpleInstance {
        static final Codec<Instance> CODEC = RecordCodecBuilder.create(builder -> builder.group(
                EntityPredicate.ADVANCEMENT_CODEC.optionalFieldOf("player").forGetter(Instance::player),
                ItemPredicate.CODEC.optionalFieldOf("input").forGetter(Instance::input),
                ItemPredicate.CODEC.optionalFieldOf("output").forGetter(Instance::output),
                ItemPredicate.CODEC.optionalFieldOf("wheel").forGetter(Instance::wheel),
                Codec.BOOL.optionalFieldOf("automatic").forGetter(Instance::automatic),
                MinMaxBounds.Ints.CODEC.optionalFieldOf("batches", MinMaxBounds.Ints.ANY).forGetter(Instance::batches)
        ).apply(builder, Instance::new));

        boolean matches(ItemStack original, RecoveryPlan plan, ItemStack tool, boolean auto, int completed) {
            if ((automatic.isPresent() && automatic.get() != auto) || !batches.matches(completed)) return false;
            if (input.isPresent() && !input.get().test(original)) return false;
            if (wheel.isPresent() && !wheel.get().test(tool)) return false;
            return output.isEmpty() || (!plan.extra().isEmpty() && output.get().test(plan.extra()))
                    || plan.materials().stream().anyMatch(output.get());
        }
    }
}
