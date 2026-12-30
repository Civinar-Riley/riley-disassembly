package dev.riley.disassembly;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;

import static dev.riley.disassembly.TestRig.require;
import static dev.riley.disassembly.TableInventory.*;
import static dev.riley.disassembly.TableMenu.*;

@GameTestHolder(Disassembly.ID)
@PrefixGameTestTemplate(false)
public final class MenuTests {
    @GameTest(template = "empty", templateNamespace = Disassembly.ID)
    public static void selectCycleStartCancel(GameTestHelper helper) {
        var r = new TestRig(helper);
        r.set(0, Items.CAKE, 1);
        r.set(1, Items.STICK, 8);
        var player = r.player();
        var menu = (TableMenu)player.containerMenu;
        menu.clicked(1, 0, ClickType.PICKUP, player);
        menu.broadcastChanges();
        require(menu.selected() == 1 && menu.getCarried().isEmpty() && menu.count() == 4, "select did not preserve input");
        require(menu.clickMenuButton(player, NEXT) && menu.count() == 1 && menu.getSlot(PREVIEW).getItem().is(Items.BAMBOO), "wrong choice");
        require(menu.clickMenuButton(player, PREVIOUS) && menu.count() == 4, "previous");
        require(menu.clickMenuButton(player, BATCH) && menu.remaining() == 2, "wrong queue");
        r.step(5);
        require(!menu.clickMenuButton(player, TOGGLE) && !menu.clickMenuButton(player, NEXT)
                && !menu.clickMenuButton(player, SELECT), "interrupted an order");
        menu.clicked(1, 0, ClickType.QUICK_MOVE, player);
        menu.clicked(WHEEL, 0, ClickType.QUICK_MOVE, player);
        require(!r.at(WHEEL).isEmpty() && r.at(1).getCount() == 8, "removed locked input");
        require(menu.clickMenuButton(player, STOP), "stop failed");
        r.step(80);
        require(r.table.progress() == 0 && r.wear() == 0, "stop spent items");
        r.stack(1, Items.STICK, 8);
        require(menu.clickMenuButton(player, START), "cannot restart");
        r.step(40);
        r.stack(1, Items.STICK, 4);
        r.output(Items.OAK_PLANKS, 2);
        r.success();
    }

    @GameTest(template = "empty", templateNamespace = Disassembly.ID)
    public static void previewIsReadOnly(GameTestHelper helper) {
        var r = new TestRig(helper);
        r.inv.setItem(0, r.sword());
        r.set(BOOKS, Items.BOOK, 1);
        var player = r.player();
        var menu = (TableMenu)player.containerMenu;
        require(menu.getSlot(PREVIEW).hasItem(), "preview missing");
        for (int i = PREVIEW; i < BAG; i++) {
            require(!menu.getSlot(i).mayPickup(player) && !menu.canDragTo(menu.getSlot(i)), "mutable preview");
            for (ClickType type : ClickType.values()) menu.clicked(i, 0, type, player);
            require(menu.quickMoveStack(player, i).isEmpty(), "shift took a preview");
        }
        require(menu.getCarried().isEmpty() && player.getInventory().isEmpty(), "ghost item escaped");
        for (int i = OUTPUT; i < SIZE; i++) require(!menu.getSlot(i).mayPlace(new ItemStack(Items.DIRT)), "writable output");
        menu.setCarried(new ItemStack(Items.DIRT));
        menu.clicked(PREVIEW, 0, ClickType.PICKUP, player);
        require(menu.getCarried().is(Items.DIRT) && menu.getSlot(PREVIEW).getItem().is(Items.IRON_INGOT), "overwrote preview");
        r.success();
    }

    @GameTest(template = "empty", templateNamespace = Disassembly.ID)
    public static void takeWhatFits(GameTestHelper helper) {
        var r = new TestRig(helper);
        var player = r.player();
        var inventory = player.getInventory();
        for (int i = 0; i < 36; i++) inventory.setItem(i, new ItemStack(Items.COBBLESTONE, 64));
        inventory.setItem(15, new ItemStack(Items.IRON_INGOT, 63));
        r.set(OUTPUT, Items.IRON_INGOT, 2);
        r.set(SIZE - 1, Items.ENCHANTED_BOOK, 1);
        var menu = (TableMenu)player.containerMenu;
        require(menu.clickMenuButton(player, COLLECT) && menu.bagNote() < 0, "missing full inventory feedback");
        r.stack(OUTPUT, Items.IRON_INGOT, 1);
        r.stack(SIZE - 1, Items.ENCHANTED_BOOK, 1);
        require(inventory.getItem(15).getCount() == 64 && r.level.getEntitiesOfClass(ItemEntity.class,
                new AABB(r.pos).inflate(2)).isEmpty(), "overflow dropped");
        inventory.setItem(0, ItemStack.EMPTY);
        inventory.setItem(30, ItemStack.EMPTY);
        menu.clicked(OUTPUT, 0, ClickType.PICKUP, player);
        require(r.at(OUTPUT).isEmpty() && menu.getCarried().isEmpty(), "output click did not collect");
        require(menu.clickMenuButton(player, COLLECT) && menu.bagNote() == 1 && !menu.hasOutput(), "missed spare");
        require(inventory.countItem(Items.ENCHANTED_BOOK) == 1 && inventory.countItem(Items.IRON_INGOT) == 65, "collection mismatch");
        r.success();
    }

    @GameTest(template = "empty", templateNamespace = Disassembly.ID)
    public static void sharedMenuAndDistance(GameTestHelper helper) {
        var r = new TestRig(helper);
        r.set(0, Items.IRON_SWORD, 1);
        var first = r.player();
        var second = r.player();
        var a = (TableMenu)first.containerMenu;
        var b = (TableMenu)second.containerMenu;
        require(a.clickMenuButton(first, START) && !b.clickMenuButton(second, START), "two simultaneous jobs");
        require(!a.clickMenuButton(second, STOP) && !a.clickMenuButton(first, 93), "wrong menu/action accepted");
        r.step(40);
        a.broadcastChanges();
        b.broadcastChanges();
        require(a.hasOutput() && b.hasOutput(), "views disagree");
        require(b.clickMenuButton(second, COLLECT) && !a.clickMenuButton(first, COLLECT), "double collection");
        require(first.getInventory().isEmpty() && second.getInventory().countItem(Items.IRON_INGOT) == 2, "player transfer mismatch");
        second.setPos(r.pos.getX() + 20, r.pos.getY(), r.pos.getZ());
        require(!b.stillValid(second) && !b.clickMenuButton(second, TOGGLE), "distant interaction");
        r.success();
    }

    @GameTest(template = "empty", templateNamespace = Disassembly.ID)
    public static void shiftTransferAndSupplyFilters(GameTestHelper helper) {
        var r = new TestRig(helper);
        r.clear(WHEEL);
        var player = r.player();
        var menu = (TableMenu)player.containerMenu;
        var inv = player.getInventory();
        inv.setItem(9, new ItemStack(Disassembly.STONE.get()));
        inv.setItem(10, new ItemStack(Items.BOOK, 4));
        inv.setItem(11, new ItemStack(Items.COAL, 3));
        inv.setItem(12, r.sword());
        for (int i = 0; i < 4; i++) menu.clicked(BAG + i, 0, ClickType.QUICK_MOVE, player);
        r.stack(WHEEL, Disassembly.STONE.get(), 1);
        r.stack(BOOKS, Items.BOOK, 4);
        r.stack(FUEL, Items.COAL, 3);
        r.stack(0, Items.IRON_SWORD, 1);
        require(inv.isEmpty(), "items left in bag");
        menu.clicked(0, 0, ClickType.QUICK_MOVE, player);
        require(inv.countItem(Items.IRON_SWORD) == 1 && r.at(0).isEmpty(), "shift did not return input");
        menu.setCarried(new ItemStack(Items.BOOK, 2));
        menu.clicked(2, 0, ClickType.PICKUP, player);
        menu.broadcastChanges();
        require(menu.selected() == 2 && menu.getSlot(PREVIEW).hasItem(), "manual placement failed");
        r.stack(2, Items.BOOK, 2);
        r.success();
    }

    @GameTest(template = "empty", templateNamespace = Disassembly.ID)
    public static void breakOnlyDropsRealItems(GameTestHelper helper) {
        var r = new TestRig(helper);
        r.inv.setItem(0, r.sword());
        r.set(BOOKS, Items.BOOK, 1);
        r.set(FUEL, Items.COAL, 2);
        r.set(SIZE - 1, Items.STICK, 3);
        var player = r.player();
        var menu = (TableMenu)player.containerMenu;
        require(menu.getSlot(PREVIEW).getItem().is(Items.IRON_INGOT), "no preview");
        r.manual();
        r.step(13);
        r.level.destroyBlock(r.pos, true);
        require(!menu.stillValid(player) && !menu.clickMenuButton(player, COLLECT), "menu outlived table");
        var drops = r.level.getEntitiesOfClass(ItemEntity.class, new AABB(r.pos).inflate(1)).stream().map(ItemEntity::getItem).toList();
        int quantity = drops.stream().mapToInt(ItemStack::getCount).sum();
        require(quantity == 9 && drops.stream().filter(s -> s.is(Disassembly.TABLE_ITEM.get())).count() == 1
                && drops.stream().noneMatch(s -> s.is(Items.IRON_INGOT) || s.is(Items.ENCHANTED_BOOK)), "actual drops " + drops);
        r.success();
    }
}
