package dev.riley.disassembly;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.entity.HopperBlockEntity;

import java.util.List;

import static dev.riley.disassembly.TestRig.require;
import static dev.riley.disassembly.TableInventory.*;

@GameTestHolder(Disassembly.ID)
@PrefixGameTestTemplate(false)
public final class MachineTests {
    @GameTest(template = "empty", templateNamespace = Disassembly.ID)
    public static void timedWheelCycle(GameTestHelper helper) {
        var r = new TestRig(helper);
        var wheels = List.of(Disassembly.STONE.get(), Disassembly.IRON.get(), Disassembly.DIAMOND.get(), Disassembly.NETHERITE.get());
        int[] ticks = {80, 40, 20, 10};
        int[] lifetimes = {64, 128, 768, 1024};
        r.set(FUEL, Items.COAL, 1);
        for (int i = 0; i < 4; i++) {
            var wheel = new ItemStack(wheels.get(i));
            require(wheel.getMaxDamage() == lifetimes[i], "wrong lifetime");
            wheel.setDamageValue(lifetimes[i] - 1);
            r.inv.setItem(WHEEL, wheel);
            r.set(0, Items.IRON_SWORD, 1);
            r.manual();
            r.step(ticks[i] - 1);
            require(!r.at(0).isEmpty() && r.wear() == lifetimes[i] - 1, "early commit");
            r.step(1);
            require(r.at(WHEEL).isEmpty() && r.at(0).isEmpty(), "last use failed");
            r.output(Items.IRON_INGOT, 2);
            r.output(Items.STICK, 1);
            r.emptyOutput();
        }
        r.stack(FUEL, Items.COAL, 1);
        r.success();
    }

    @GameTest(template = "empty", templateNamespace = Disassembly.ID)
    public static void oneCoalPerWheel(GameTestHelper helper) {
        var r = new TestRig(helper);
        r.auto();
        var wheels = List.of(Disassembly.STONE.get(), Disassembly.IRON.get(), Disassembly.DIAMOND.get(), Disassembly.NETHERITE.get());
        int[] counts = {20, 40, 80, 160};
        for (int i = 0; i < wheels.size(); i++) {
            r.set(WHEEL, wheels.get(i), 1);
            r.set(FUEL, Items.COAL, 1);
            for (int slot = 0; slot < INPUTS; slot++) r.set(slot, Items.CRAFTING_TABLE, 64);
            r.step(1600);
            require(r.wear() == counts[i] && r.table.heat() == 0, "coal efficiency for " + wheels.get(i) + ": " + r.wear());
            r.output(Items.OAK_PLANKS, 4 * counts[i]);
            r.clear(OUTPUT); // At 160 batches all ten slots are exactly full. Isolate the fuel check.
            r.step(5);
            r.status(Status.NEED_FUEL);
            require(r.wear() == counts[i], "processed past fuel limit");
            r.emptyOutput();
        }
        r.success();
    }

    @GameTest(template = "empty", templateNamespace = Disassembly.ID)
    public static void shiftQueueUsesOriginalCount(GameTestHelper helper) {
        var r = new TestRig(helper);
        r.set(0, Items.OAK_SLAB, 14);
        r.set(1, Items.IRON_SWORD, 1);
        require(r.table.begin(true, null) && r.table.remaining() == 2, "wrong initial queue");
        r.step(10);
        var extra = new ItemStack(Items.OAK_SLAB, 6);
        require(r.port(Direction.UP).insertItem(0, extra, false).isEmpty(), "external top-up failed");
        r.step(120);
        r.stack(0, Items.OAK_SLAB, 8);
        r.stack(1, Items.IRON_SWORD, 1);
        r.output(Items.OAK_PLANKS, 6);
        require(r.table.remaining() == 0 && r.wear() == 2, "consumed a later delivery");
        r.success();
    }

    @GameTest(template = "empty", templateNamespace = Disassembly.ID)
    public static void missingBooksBlocksLaterSlots(GameTestHelper helper) {
        var r = new TestRig(helper);
        r.set(0, Items.OAK_SLAB, 2);
        r.inv.setItem(1, r.sword());
        r.set(2, Items.STICK, 8);
        r.set(FUEL, Items.COAL, 1);
        r.auto();
        r.step(100);
        r.status(Status.NEED_BOOKS);
        require(r.table.selected() == 1 && r.table.progress() == 0 && r.table.heat() == 0 && r.wear() == 0, "wrong waiting state");
        r.stack(FUEL, Items.COAL, 1);
        r.stack(2, Items.STICK, 8);
        r.set(BOOKS, Items.BOOK, 1);
        r.step(40);
        r.output(Items.IRON_INGOT, 2);
        r.output(Items.ENCHANTED_BOOK, 1);
        r.stack(2, Items.STICK, 8);
        r.step(80);
        r.output(Items.OAK_PLANKS, 4);
        r.stack(0, Items.OAK_SLAB, 2);
        r.status(Status.PARTIAL);
        require(r.wear() == 3 && r.table.heat() == 1480, "wrong cost for mixed load");
        r.step(150);
        require(r.table.heat() == 1480, "idle heat loss");
        r.success();
    }

    @GameTest(template = "empty", templateNamespace = Disassembly.ID)
    public static void noBypassOfBlockedInput(GameTestHelper helper) {
        var r = new TestRig(helper);
        r.set(0, Items.NETHERITE_SWORD, 1);
        r.set(1, Items.IRON_SWORD, 1);
        r.set(FUEL, Items.COAL, 1);
        r.auto();
        r.step(45);
        r.status(Status.NO_RECIPE);
        r.stack(1, Items.IRON_SWORD, 1);
        r.stack(FUEL, Items.COAL, 1);
        r.clear(0);
        r.clear(WHEEL);
        r.step(45);
        r.status(Status.NEED_WHEEL);
        r.stack(FUEL, Items.COAL, 1);
        r.set(WHEEL, Disassembly.IRON.get(), 1);
        r.step(40);
        r.output(Items.IRON_INGOT, 2);
        r.success();
    }

    @GameTest(template = "empty", templateNamespace = Disassembly.ID)
    public static void pauseResumeAndPersist(GameTestHelper helper) {
        var r = new TestRig(helper);
        r.set(0, Items.IRON_SWORD, 1);
        r.set(FUEL, Items.COAL, 2);
        r.auto();
        r.step(13);
        require(r.level.getBlockState(r.pos).getValue(TableBlock.LIT), "firebox did not light");
        r.signal(true);
        r.step(50);
        r.status(Status.POWERED);
        require(r.table.heat() == 1587 && r.table.progress() == 13 && !r.level.getBlockState(r.pos).getValue(TableBlock.LIT), "pause lost progress");
        var registries = r.level.registryAccess();
        var save = r.table.saveWithoutMetadata(registries);
        r.level.removeBlockEntity(r.pos);
        var recreated = new TableEntity(r.pos, r.level.getBlockState(r.pos));
        recreated.loadWithComponents(save, registries);
        r.level.setBlockEntity(recreated);
        require(recreated.heat() == 1587 && recreated.automatic() && recreated.progress() == 13, "bad restoration");
        r.signal(false);
        for (int i = 0; i < 27; i++) TableEntity.serverTick(r.level, r.pos, r.level.getBlockState(r.pos), recreated);
        require(recreated.heat() == 1560 && recreated.inventory.getItem(FUEL).getCount() == 1, "burned extra fuel");
        require(recreated.inventory.getItem(0).isEmpty() && recreated.inventory.getItem(OUTPUT).getCount() == 2, "batch lost after reload");
        r.success();
    }

    @GameTest(template = "empty", templateNamespace = Disassembly.ID)
    public static void rememberRecipePerTable(GameTestHelper helper) {
        var r = new TestRig(helper);
        r.set(0, Items.STICK, 4);
        require(r.plan().count() == 4 && r.plan().choices() >= 2 && r.plan().materials().getFirst().is(Items.OAK_PLANKS), "wrong default");
        require(r.table.cycle(1) && r.plan().count() == 1 && r.plan().materials().getFirst().is(Items.BAMBOO), "cannot switch");
        var save = r.table.saveWithoutMetadata(r.level.registryAccess());
        r.table.cycle(-1);
        r.table.loadWithComponents(save, r.level.registryAccess());
        r.clear(0);
        r.set(2, Items.STICK, 1);
        r.set(FUEL, Items.COAL, 1);
        r.auto();
        require(!r.table.cycle(-1), "changed recipe in auto");
        r.step(40);
        r.output(Items.BAMBOO, 2);
        var other = r.pos.east();
        r.level.setBlockAndUpdate(other, Disassembly.TABLE.get().defaultBlockState());
        var second = (TableEntity)r.level.getBlockEntity(other);
        second.inventory.setItem(0, new ItemStack(Items.STICK, 4));
        require(second.view().plan().count() == 4, "selection leaked to another machine");
        r.success();
    }

    @GameTest(template = "empty", templateNamespace = Disassembly.ID)
    public static void refuseFullThenMerge(GameTestHelper helper) {
        var r = new TestRig(helper);
        r.set(0, Items.IRON_SWORD, 1);
        r.set(FUEL, Items.COAL, 1);
        for (int i = OUTPUT; i < SIZE; i++) r.set(i, Items.COBBLESTONE, 64);
        r.auto();
        r.step(45);
        r.status(Status.OUTPUT_FULL);
        r.set(OUTPUT + 4, Items.IRON_INGOT, 63);
        r.clear(SIZE - 1);
        r.step(50);
        r.status(Status.OUTPUT_FULL);
        r.stack(OUTPUT + 4, Items.IRON_INGOT, 63);
        r.stack(FUEL, Items.COAL, 1);
        require(r.wear() == 0 && r.table.progress() == 0, "partial insertion spent something");
        r.set(OUTPUT + 4, Items.IRON_INGOT, 62);
        r.step(40);
        r.stack(OUTPUT + 4, Items.IRON_INGOT, 64);
        r.stack(SIZE - 1, Items.STICK, 1);
        r.success();
    }

    @GameTest(template = "empty", templateNamespace = Disassembly.ID)
    public static void lavaBucketNeedsSpace(GameTestHelper helper) {
        var r = new TestRig(helper);
        r.set(0, Items.IRON_SWORD, 1);
        r.set(FUEL, Items.LAVA_BUCKET, 1);
        for (int i = OUTPUT; i < SIZE - 2; i++) r.set(i, Items.COBBLESTONE, 64);
        r.auto();
        r.step(10);
        r.status(Status.OUTPUT_FULL);
        r.stack(FUEL, Items.LAVA_BUCKET, 1);
        require(r.at(SIZE - 1).isEmpty() && r.table.heat() == 0, "burned without space");
        r.clear(OUTPUT);
        r.step(1);
        r.stack(SIZE - 1, Items.BUCKET, 1);
        require(r.at(FUEL).isEmpty() && r.table.heat() == 19999, "wrong lava time");
        r.step(39);
        r.output(Items.BUCKET, 1);
        r.output(Items.IRON_INGOT, 2);
        r.output(Items.STICK, 1);
        r.success();
    }

    @GameTest(template = "empty", templateNamespace = Disassembly.ID)
    public static void fuelRunsOutMidBatch(GameTestHelper helper) {
        var r = new TestRig(helper);
        r.set(0, Items.CRAFTING_TABLE, 5);
        r.set(FUEL, Items.STICK, 1);
        r.auto();
        r.step(120);
        r.status(Status.NEED_FUEL);
        require(r.table.heat() == 0 && r.table.progress() == 20 && r.wear() == 2, "missing fuel did not pause");
        r.stack(0, Items.CRAFTING_TABLE, 3);
        r.set(FUEL, Items.COAL, 1);
        r.step(20);
        require(r.table.heat() == 1580 && r.wear() == 3, "fuel did not resume");
        r.auto();
        r.manual();
        r.step(40);
        require(r.table.heat() == 1580 && r.wear() == 4, "manual used residual heat");
        r.success();
    }

    @GameTest(template = "empty", templateNamespace = Disassembly.ID)
    public static void simulatedAndDirectionalPorts(GameTestHelper helper) {
        var r = new TestRig(helper);
        r.clear(WHEEL);
        var top = r.port(Direction.UP);
        var bottom = r.port(Direction.DOWN);
        require(top.getSlots() == 3 && bottom.getSlots() == 10, "bad vertical slot count");
        var wood = new ItemStack(Items.OAK_PLANKS, 64);
        require(top.insertItem(2, wood, true).isEmpty() && r.at(2).isEmpty() && wood.getCount() == 64, "simulation mutated input");
        require(top.insertItem(2, wood.copyWithCount(2), false).isEmpty(), "wood cannot enter top");
        require(!top.insertItem(0, wood.copyWithCount(1), false).isEmpty(), "split existing stack");
        require(top.extractItem(2, 2, false).isEmpty(), "input extracted");
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            var side = r.port(dir);
            require(side.getSlots() == 3, "side size");
            require(!side.insertItem(0, new ItemStack(Items.COAL), false).isEmpty(), "wrong fuel slot");
            require(!side.insertItem(1, new ItemStack(Items.ENCHANTED_BOOK), false).isEmpty(), "took enchanted book as supply");
            require(side.insertItem(1, new ItemStack(Items.BOOK), false).isEmpty(), "side books");
            require(side.insertItem(2, new ItemStack(Items.COAL), false).isEmpty(), "side fuel");
            require(side.extractItem(1, 1, false).isEmpty() && side.extractItem(2, 1, false).isEmpty(), "supplies extracted");
        }
        require(r.port(Direction.EAST).insertItem(0, new ItemStack(Disassembly.DIAMOND.get()), false).isEmpty(), "wheel input");
        r.stack(BOOKS, Items.BOOK, 4);
        r.stack(FUEL, Items.COAL, 4);
        require(!bottom.insertItem(0, wood, false).isEmpty(), "bottom insertion");
        r.set(SIZE - 1, Items.DIAMOND, 3);
        require(bottom.extractItem(9, 2, true).getCount() == 2, "spare simulation failed");
        r.stack(SIZE - 1, Items.DIAMOND, 3);
        require(bottom.extractItem(9, 2, false).getCount() == 2, "spare extraction failed");
        r.stack(SIZE - 1, Items.DIAMOND, 1);
        r.success();
    }

    @GameTest(template = "empty", templateNamespace = Disassembly.ID)
    public static void lavaAndBookPreferSpare(GameTestHelper helper) {
        var r = new TestRig(helper);
        r.inv.setItem(0, r.sword());
        r.set(BOOKS, Items.BOOK, 1);
        r.set(FUEL, Items.LAVA_BUCKET, 1);
        r.auto();
        r.step(40);
        r.stack(SIZE - 1, Items.ENCHANTED_BOOK, 1);
        r.output(Items.BUCKET, 1);
        r.output(Items.IRON_INGOT, 2);
        r.output(Items.STICK, 1);
        r.success();
    }

    @GameTest(template = "empty", templateNamespace = Disassembly.ID, timeoutTicks = 180)
    public static void realHopperChain(GameTestHelper helper) {
        var r = new TestRig(helper);
        r.clear(WHEEL);
        var top = hopper(r, r.pos.above(), Direction.DOWN);
        var side = hopper(r, r.pos.east(), Direction.WEST);
        var bottom = hopper(r, r.pos.below(), Direction.DOWN);
        top.setItem(0, r.sword());
        side.setItem(0, new ItemStack(Disassembly.IRON.get()));
        side.setItem(1, new ItemStack(Items.BOOK, 2));
        side.setItem(2, new ItemStack(Items.COAL, 2));
        r.auto();
        helper.succeedWhen(() -> {
            helper.assertTrue(bottom.countItem(Items.IRON_INGOT) == 2 && bottom.countItem(Items.STICK) == 1
                    && bottom.countItem(Items.ENCHANTED_BOOK) == 1, "hopper did not extract all products including spare");
            helper.assertTrue(r.wear() == 1 && r.at(BOOKS).getCount() == 1 && r.at(FUEL).getCount() == 1, "hopper stole supplies");
            helper.assertTrue(top.isEmpty() && side.isEmpty(), "top or side delivery incomplete");
        });
    }

    private static HopperBlockEntity hopper(TestRig r, BlockPos pos, Direction direction) {
        r.level.setBlockAndUpdate(pos, Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, direction));
        return (HopperBlockEntity)r.level.getBlockEntity(pos);
    }
}
