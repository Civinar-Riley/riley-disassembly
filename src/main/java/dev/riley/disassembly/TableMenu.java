package dev.riley.disassembly;

import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import static dev.riley.disassembly.TableInventory.*;

public final class TableMenu extends AbstractContainerMenu {
    static final int SELECT = 0, PREVIOUS = 3, NEXT = 4, START = 5, BATCH = 6, STOP = 7, TOGGLE = 8, COLLECT = 9;
    static final int PREVIEW = SIZE, BAG = PREVIEW + Packing.SIZE, END = BAG + 36;
    static final int LEFT = 8, MIDDLE = 80, RIGHT = 152, FIRST_Y = 37, SUPPLY_Y = 71, SPARE_Y = 94;
    static final int BAG_X = 26, BAG_Y = 150, HOTBAR_Y = 208;
    private static final int SELECTED = 0, AUTO = 1, HEAT_LOW = 2, HEAT_HIGH = 3, TIME = 4, DURATION = 5,
            REMAINING = 6, STATUS = 7, CHOICE = 8, CHOICES = 9, COUNT = 10, COST = 11, BAG_NOTE = 12;
    @Nullable private final TableEntity table;
    private final TableInventory storage;
    private final SimpleContainer preview = new SimpleContainer(Packing.SIZE);
    private final SimpleContainerData data = new SimpleContainerData(BAG_NOTE + 1);
    private long noteUntil;
    private RecoveryPlan lastPreview;

    TableMenu(int id, Inventory inventory, @Nullable TableEntity table) {
        super(Disassembly.MENU.get(), id);
        this.table = table;
        storage = table == null ? new TableInventory() : table.inventory;
        for (int i = 0; i < INPUTS; i++) addStorage(i, LEFT + 18 * i, FIRST_Y);
        for (int i = 0; i < 3; i++) addStorage(WHEEL + i, LEFT + 18 * i, SUPPLY_Y);
        for (int i = 0; i < Packing.SIZE; i++) addStorage(OUTPUT + i, gridX(RIGHT, i), gridY(i));
        for (int i = 0; i < Packing.SIZE; i++) {
            addSlot(new Slot(preview, i, gridX(MIDDLE, i) + 1, gridY(i) + 1) {
                @Override public boolean mayPlace(ItemStack stack) { return false; }
                @Override public boolean mayPickup(Player player) { return false; }
                @Override public boolean isFake() { return true; }
            });
        }
        for (int i = 0; i < 27; i++) addSlot(new Slot(inventory, i + 9, BAG_X + 1 + i % 9 * 18, BAG_Y + 1 + i / 9 * 18));
        for (int i = 0; i < 9; i++) addSlot(new Slot(inventory, i, BAG_X + 1 + i * 18, HOTBAR_Y + 1));
        addDataSlots(data);
        refresh();
    }

    static int gridX(int start, int i) { return start + (i == Packing.SPARE ? 2 : i % 3) * 18; }
    static int gridY(int i) { return i == Packing.SPARE ? SPARE_Y : FIRST_Y + i / 3 * 18; }

    private void addStorage(int slotId, int x, int y) {
        addSlot(new Slot(storage, slotId, x + 1, y + 1) {
            @Override public boolean mayPlace(ItemStack stack) { return storage.canPlaceItem(slotId, stack); }
            @Override public boolean mayPickup(Player player) {
                boolean locked = table == null ? remaining() > 0 : table.remaining() > 0;
                int current = table == null ? selected() : table.selected();
                return !locked || (slotId != current && slotId != WHEEL);
            }
        });
    }

    private void refresh() {
        if (table == null || table.isRemoved()) return;
        var view = table.view();
        var plan = view.plan();
        if (lastPreview != plan) {
            Packing layout = plan.preview();
            for (int i = 0; i < Packing.SIZE; i++) preview.setItem(i, layout.get(i));
            lastPreview = plan;
        }
        data.set(SELECTED, table.selected());
        data.set(AUTO, table.automatic() ? 1 : 0);
        data.set(HEAT_LOW, table.heat() & 0xffff);
        data.set(HEAT_HIGH, table.heat() >>> 16);
        data.set(TIME, table.progress());
        data.set(DURATION, view.duration());
        data.set(REMAINING, table.remaining());
        data.set(STATUS, view.status().ordinal());
        data.set(CHOICE, plan.index());
        data.set(CHOICES, plan.choices());
        data.set(COUNT, plan.count());
        data.set(COST, plan.books());
        if (table.getLevel().getGameTime() >= noteUntil) data.set(BAG_NOTE, 0);
    }

    @Override public void broadcastChanges() { refresh(); super.broadcastChanges(); }
    @Override public void broadcastFullState() { refresh(); super.broadcastFullState(); }
    int selected() { return data.get(SELECTED); }
    boolean automatic() { return data.get(AUTO) != 0; }
    int heat() { return (data.get(HEAT_HIGH) << 16) | (data.get(HEAT_LOW) & 0xffff); }
    int progress() { return data.get(TIME); }
    int duration() { return data.get(DURATION); }
    int remaining() { return data.get(REMAINING); }
    Status status() { return Status.values()[data.get(STATUS)]; }
    int choice() { return data.get(CHOICE); }
    int choices() { return data.get(CHOICES); }
    int count() { return data.get(COUNT); }
    int cost() { return data.get(COST); }
    int bagNote() { return data.get(BAG_NOTE); }
    boolean hasOutput() {
        for (int i = OUTPUT; i < SIZE; i++) if (getSlot(i).hasItem()) return true;
        return false;
    }

    @Override
    public boolean stillValid(Player player) {
        return table == null || (!table.isRemoved() && table.getLevel() == player.level()
                && player.level().getBlockEntity(table.getBlockPos()) == table
                && stillValid(ContainerLevelAccess.create(player.level(), table.getBlockPos()), player, Disassembly.TABLE.get()));
    }

    @Override
    public boolean clickMenuButton(Player player, int action) {
        if (table == null || player.containerMenu != this || player.isSpectator() || !stillValid(player)) return false;
        boolean accepted = switch (action) {
            case SELECT, SELECT + 1, SELECT + 2 -> table.select(action);
            case PREVIOUS -> table.cycle(-1);
            case NEXT -> table.cycle(1);
            case START, BATCH -> table.begin(action == BATCH, player.getUUID());
            case STOP -> table.stop();
            case TOGGLE -> table.toggle(player.getUUID());
            case COLLECT -> collect(player, OUTPUT, SIZE);
            default -> false;
        };
        if (accepted) broadcastChanges();
        return accepted;
    }

    private boolean collect(Player player, int start, int end) {
        int moved = 0;
        boolean full = false;
        for (int i = start; i < end; i++) {
            int before = getSlot(i).getItem().getCount();
            if (before == 0) continue;
            quickMoveStack(player, i);
            int left = getSlot(i).getItem().getCount();
            moved += before - left;
            if (left != 0) full = true;
        }
        if (moved == 0 && !full) return false;
        if (table != null) {
            data.set(BAG_NOTE, full ? -1 : moved);
            noteUntil = player.level().getGameTime() + 60;
        }
        return true;
    }

    @Override
    public void clicked(int index, int button, ClickType type, Player player) {
        if (index >= PREVIEW && index < BAG) return;
        if (type == ClickType.PICKUP && button == 0 && getCarried().isEmpty()) {
            if (index >= 0 && index < INPUTS && getSlot(index).hasItem()) {
                if (table != null) table.select(index);
                return;
            }
            if (index >= OUTPUT && index < SIZE) {
                collect(player, index, index + 1);
                return;
            }
        }
        super.clicked(index, button, type, player);
        if (table != null && index >= 0 && index < INPUTS && getSlot(index).hasItem()
                && (type == ClickType.PICKUP || type == ClickType.SWAP)) table.select(index);
    }

    @Override public boolean canDragTo(Slot slot) { return slot.container != preview; }
    @Override public boolean canTakeItemForPickAll(ItemStack stack, Slot slot) { return slot.container != preview; }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (index < 0 || index >= END || (index >= PREVIEW && index < BAG)) return ItemStack.EMPTY;
        var slot = getSlot(index);
        if (!slot.hasItem() || !slot.mayPickup(player)) return ItemStack.EMPTY;
        var stack = slot.getItem();
        var original = stack.copy();
        if (index < SIZE) {
            if (!moveItemStackTo(stack, BAG, END, true)) return ItemStack.EMPTY;
        } else {
            int destination = -1;
            for (int i = WHEEL; i < OUTPUT; i++) {
                if (storage.canPlaceItem(i, stack)) { destination = i; break; }
            }
            if (destination != -1) {
                if (!moveItemStackTo(stack, destination, destination + 1, false)) return ItemStack.EMPTY;
            } else {
                int[] before = { storage.getItem(0).getCount(), storage.getItem(1).getCount(), storage.getItem(2).getCount() };
                if (!moveItemStackTo(stack, 0, INPUTS, false)) return ItemStack.EMPTY;
                if (table != null) for (int i = 0; i < INPUTS; i++) {
                    if (storage.getItem(i).getCount() > before[i]) { table.select(i); break; }
                }
            }
        }
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        slot.onTake(player, stack);
        return original;
    }
}
