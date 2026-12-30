package dev.riley.disassembly;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.items.IItemHandler;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static dev.riley.disassembly.TableInventory.*;

public final class TableEntity extends BlockEntity implements MenuProvider {
    final TableInventory inventory = new TableInventory();
    private final Map<ResourceLocation, ResourceLocation> preferences = new HashMap<>();
    private int selected;
    private boolean automatic;
    private int heat;
    private int progress;
    private Order order;
    // A manual order or an uninterrupted automatic session belongs to its initiator.
    @Nullable private UUID operator;
    private View cached;
    private Object generation;
    private boolean powered;

    record View(RecoveryPlan plan, Status status, int duration, int burn, ItemStack fuelReturn) {
        boolean ready() { return status == Status.READY; }
    }

    /** The batch size, original item, recipe and promised output must survive a reload together. */
    private static final class Order {
        final ItemStack original;
        final ResourceLocation recipe;
        final int books;
        final NonNullList<ItemStack> results;
        int remaining;
        int completed;
        int duration;

        Order(ItemStack input, RecoveryPlan plan, int remaining, int duration) {
            this.original = input.copyWithCount(plan.count());
            this.recipe = plan.id();
            this.remaining = remaining;
            this.duration = duration;
            this.books = plan.books();
            results = NonNullList.withSize(Packing.SIZE, ItemStack.EMPTY);
            var preview = plan.preview();
            for (int i = 0; i < Packing.SIZE; i++) results.set(i, preview.get(i));
        }

        Order(CompoundTag tag, HolderLookup.Provider registries) {
            original = ItemStack.parseOptional(registries, tag.getCompound("Original"));
            recipe = ResourceLocation.tryParse(tag.getString("Recipe"));
            remaining = Mth.clamp(tag.getInt("Remaining"), 0, 99);
            completed = Mth.clamp(tag.getInt("Completed"), 0, 99);
            duration = tag.getInt("Duration");
            books = tag.getInt("Books");
            results = NonNullList.withSize(Packing.SIZE, ItemStack.EMPTY);
            ContainerHelper.loadAllItems(tag, results, registries);
        }

        CompoundTag save(HolderLookup.Provider registries) {
            var tag = new CompoundTag();
            tag.put("Original", original.save(registries));
            tag.putString("Recipe", recipe.toString());
            tag.putInt("Remaining", remaining);
            tag.putInt("Completed", completed);
            tag.putInt("Duration", duration);
            tag.putInt("Books", books);
            return ContainerHelper.saveAllItems(tag, results, registries);
        }

        boolean matches(ItemStack input, RecoveryPlan plan) {
            if (!plan.valid() || !plan.id().equals(recipe) || books != plan.books() || original.getCount() != plan.count()
                    || !ItemStack.isSameItemSameComponents(input, original) || input.getCount() < plan.count()) return false;
            var preview = plan.preview();
            for (int i = 0; i < Packing.SIZE; i++) if (!ItemStack.matches(results.get(i), preview.get(i))) return false;
            return true;
        }
    }

    public TableEntity(BlockPos pos, BlockState state) {
        super(Disassembly.ENTITY.get(), pos, state);
        inventory.addListener(ignored -> changed());
    }

    IItemHandler port(Direction side) { return isRemoved() ? null : inventory.port(side); }
    @Override public Component getDisplayName() { return Component.translatable("screen.riley_disassembly.title"); }
    @Override public TableMenu createMenu(int id, Inventory inv, Player player) { return new TableMenu(id, inv, this); }
    int selected() { return selected; }
    boolean automatic() { return automatic; }
    int heat() { return heat; }
    int progress() { return progress; }
    int remaining() { return order == null ? 0 : order.remaining; }

    private void changed() {
        cached = null;
        setChanged();
    }

    private ResourceLocation itemId(int slot) {
        return BuiltInRegistries.ITEM.getKey(inventory.getItem(slot).getItem());
    }

    private RecoveryPlan planAt(int slot) {
        return Recovery.plan(level, inventory.getItem(slot), preferences.get(itemId(slot)));
    }

    boolean select(int slot) {
        if (automatic || order != null || slot < 0 || slot >= INPUTS) return false;
        selected = slot;
        changed();
        return true;
    }

    boolean cycle(int delta) {
        if (automatic || order != null) return false;
        var plan = view().plan();
        if (plan.choices() < 2) return false;
        var choices = CraftingIndex.get(level).choices(level, inventory.getItem(selected).getItem());
        int index = Math.floorMod(plan.index() + delta, choices.size());
        preferences.put(itemId(selected), choices.get(index).id());
        changed();
        return true;
    }

    boolean toggle(@Nullable UUID player) {
        if (!automatic && order != null) return false;
        automatic = !automatic;
        if (automatic) operator = player;
        clearOrder();
        return true;
    }

    boolean begin(boolean all, @Nullable UUID player) {
        if (automatic || order != null) return false;
        View view = view();
        if (!view.ready()) return false;
        var stack = inventory.getItem(selected);
        int batches = all ? stack.getCount() / view.plan().count() : 1;
        order = new Order(stack, view.plan(), batches, view.duration());
        operator = player;
        changed();
        return true;
    }

    boolean stop() {
        if (automatic || order == null) return false;
        clearOrder();
        return true;
    }

    private void clearOrder() {
        progress = 0;
        order = null;
        if (!automatic) operator = null;
        changed();
    }

    private int nextInput() {
        int partial = -1;
        for (int i = 0; i < INPUTS; i++) {
            var input = inventory.getItem(i);
            if (input.isEmpty()) continue;
            // Skip only short stacks. A blocked item or a missing book stalls the entire table.
            if (!planAt(i).partial(input)) return i;
            if (partial == -1) partial = i;
        }
        return Math.max(0, partial);
    }

    View view() {
        CraftingIndex live = CraftingIndex.get(level);
        boolean signal = automatic && level.hasNeighborSignal(worldPosition);
        if (cached != null && generation == live.generation && powered == signal) return cached;
        generation = live.generation;
        powered = signal;
        if (order != null && !order.matches(inventory.getItem(selected), planAt(selected))) clearOrder();
        if (automatic && order == null) selected = nextInput();
        var plan = planAt(selected);
        var wheel = Wheel.of(inventory.getItem(WHEEL));
        if (order != null && wheel != Wheel.EMPTY && order.duration != wheel.ticks) {
            progress = 0;
            order.duration = wheel.ticks;
            setChanged();
        }
        Status status = powered ? Status.POWERED : plan.status();
        int burn = 0;
        ItemStack remainder = ItemStack.EMPTY;
        if (status == Status.READY) {
            if (plan.partial(inventory.getItem(selected))) status = Status.PARTIAL;
            else if (plan.books() > 0 && (!inventory.canPlaceItem(BOOKS, inventory.getItem(BOOKS))
                    || inventory.getItem(BOOKS).getCount() < plan.books())) status = Status.NEED_BOOKS;
            else if (wheel == Wheel.EMPTY) status = Status.NEED_WHEEL;
            else {
                if (automatic && heat <= 0) {
                    var fuel = inventory.getItem(FUEL);
                    burn = TableInventory.burnTime(fuel);
                    if (burn > 0 && fuel.hasCraftingRemainingItem()) remainder = fuel.copyWithCount(1).getCraftingRemainingItem();
                }
                var capacity = new Packing(inventory);
                if (!capacity.insert(remainder, plan.extra().isEmpty()) || !capacity.add(plan)) status = Status.OUTPUT_FULL;
                else if (automatic && heat <= 0 && burn <= 0) status = Status.NEED_FUEL;
            }
        }
        return cached = new View(plan, status, wheel.ticks, burn, remainder);
    }

    static void serverTick(Level level, BlockPos pos, BlockState state, TableEntity table) {
        boolean working = (table.automatic || table.order != null) && table.advance();
        if (table.isRemoved()) return; // A data pack can remove the table in an advancement reward.
        Wheel wheel = Wheel.of(table.inventory.getItem(WHEEL));
        boolean lit = working && table.automatic && wheel != Wheel.EMPTY;
        if (state.getValue(TableBlock.LIT) != lit || state.getValue(TableBlock.WHEEL) != wheel) {
            level.setBlock(pos, state.setValue(TableBlock.LIT, lit).setValue(TableBlock.WHEEL, wheel), Block.UPDATE_CLIENTS);
        }
    }

    private boolean advance() {
        View view = view();
        if (!view.ready() || (!automatic && order == null)) return false;
        if (order == null) order = new Order(inventory.getItem(selected), view.plan(), 1, view.duration());
        boolean completing = progress + 1 >= order.duration;
        // Plan the whole tick first. A lava bucket can require the last free output slot.
        Packing outputs = null;
        if (completing || (automatic && heat == 0 && !view.fuelReturn().isEmpty())) {
            outputs = new Packing(inventory);
            if (automatic && heat == 0 && !outputs.insert(view.fuelReturn(), view.plan().extra().isEmpty())) return false;
            if (completing && !outputs.add(view.plan())) return false;
        }
        if (automatic) {
            if (heat == 0) {
                heat = view.burn();
                inventory.removeItem(FUEL, 1);
            }
            if (--heat == 0) cached = null;
        }
        if (outputs != null) outputs.apply(inventory);
        if (completing) finish(view.plan());
        else progress++;
        // Progress must survive chunk unloads, without issuing neighbor updates on every tick.
        level.blockEntityChanged(worldPosition);
        return true;
    }

    private void finish(RecoveryPlan plan) {
        inventory.removeItem(selected, plan.count());
        if (plan.books() > 0) inventory.removeItem(BOOKS, plan.books());
        var wheel = inventory.getItem(WHEEL);
        boolean broken = wheel.getDamageValue() + 1 >= wheel.getMaxDamage();
        if (broken) {
            inventory.setItem(WHEEL, ItemStack.EMPTY);
            level.playSound(null, worldPosition, SoundEvents.ITEM_BREAK, SoundSource.BLOCKS, 0.6F, 1.0F);
        } else {
            var worn = wheel.copy();
            worn.setDamageValue(wheel.getDamageValue() + 1);
            inventory.setItem(WHEEL, worn);
        }
        if (!automatic) level.playSound(null, worldPosition, SoundEvents.GRINDSTONE_USE, SoundSource.BLOCKS, 0.42F, 1.15F);
        var finished = order;
        var player = operator == null ? null : level.getServer().getPlayerList().getPlayer(operator);
        finished.completed++;
        if (--finished.remaining <= 0) clearOrder();
        else {
            progress = 0;
            changed();
        }
        // Advancement rewards may run commands. Commit the entire batch before notifying listeners.
        if (player != null) Disassembly.DISASSEMBLE.get().trigger(player, finished.original, plan, wheel, automatic, finished.completed);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        ContainerHelper.saveAllItems(tag, inventory.getItems(), registries);
        tag.putInt("Selected", selected);
        tag.putBoolean("Auto", automatic);
        if (operator != null) tag.putUUID("Operator", operator);
        tag.putInt("Heat", heat);
        tag.putInt("Progress", progress);
        if (order != null) tag.put("Order", order.save(registries));
        CompoundTag choices = new CompoundTag();
        preferences.forEach((item, recipe) -> choices.putString(item.toString(), recipe.toString()));
        tag.put("Choices", choices);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        inventory.getItems().clear();
        ContainerHelper.loadAllItems(tag, inventory.getItems(), registries);
        selected = Mth.clamp(tag.getInt("Selected"), 0, INPUTS - 1);
        automatic = tag.getBoolean("Auto");
        heat = Math.max(0, tag.getInt("Heat"));
        order = tag.contains("Order") ? new Order(tag.getCompound("Order"), registries) : null;
        if (order != null && (order.original.isEmpty() || order.recipe == null || order.remaining == 0 || order.duration <= 0)) order = null;
        operator = (automatic || order != null) && tag.hasUUID("Operator") ? tag.getUUID("Operator") : null;
        progress = order == null ? 0 : Mth.clamp(tag.getInt("Progress"), 0, order.duration - 1);
        preferences.clear();
        CompoundTag choices = tag.getCompound("Choices");
        for (String key : choices.getAllKeys()) {
            var item = ResourceLocation.tryParse(key);
            var recipe = ResourceLocation.tryParse(choices.getString(key));
            if (item != null && recipe != null) preferences.put(item, recipe);
        }
        cached = null;
        generation = null;
    }
}
