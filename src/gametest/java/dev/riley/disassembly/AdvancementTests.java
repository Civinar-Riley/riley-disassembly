package dev.riley.disassembly;

import net.minecraft.advancements.AdvancementProgress;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

import static dev.riley.disassembly.TableInventory.*;
import static dev.riley.disassembly.TableMenu.*;
import static dev.riley.disassembly.TestRig.require;

@GameTestHolder(Disassembly.ID)
@PrefixGameTestTemplate(false)
public final class AdvancementTests {
    /** Use the server player list, menu validation and live advancement listeners. */
    private static final class Operator implements AutoCloseable {
        final TestRig rig;
        final ServerPlayer player;

        @SuppressWarnings("removal")
        Operator(TestRig rig) {
            this.rig = rig;
            player = rig.helper.makeMockServerPlayerInLevel();
            player.setPos(rig.pos.getX() + 1.5, rig.pos.getY(), rig.pos.getZ() + .5);
        }

        void open() {
            rig.helper.useBlock(TestRig.CENTER, player);
            require(player.containerMenu instanceof TableMenu, "failed to open the table");
        }

        void press(int button) {
            require(player.containerMenu.clickMenuButton(player, button), "rejected button " + button);
        }

        AdvancementProgress progress(String name) {
            var id = Disassembly.id("workshop/" + name);
            var holder = rig.level.getServer().getAdvancements().get(id);
            require(holder != null, "missing advancement " + id);
            return player.getAdvancements().getOrStartProgress(holder);
        }

        boolean done(String name) { return progress(name).isDone(); }

        @Override public void close() {
            player.closeContainer();
            rig.level.getServer().getPlayerList().remove(player);
        }
    }

    @GameTest(template = "empty", templateNamespace = Disassembly.ID)
    public static void onlyCompletedWorkBelongsToInitiator(GameTestHelper helper) {
        var r = new TestRig(helper);
        r.set(0, Items.OAK_SLAB, 12);
        try (var a = new Operator(r); var b = new Operator(r)) {
            require(!a.done("root") && !b.done("root"), "root granted on login");
            a.player.getInventory().setItem(1, new ItemStack(Disassembly.TABLE_ITEM.get()));
            a.player.inventoryMenu.broadcastChanges();
            require(a.done("root") && !b.done("root"), "inventory unlock failed");
            a.open();
            b.open();
            require(b.done("root") && !b.done("first"), "opening a shared table should only unlock the root");
            b.press(BATCH);
            r.step(39);
            b.press(STOP);
            require(!b.done("first") && !b.done("batch"), "cancelled order counted");
            a.press(BATCH);
            require(!b.player.containerMenu.clickMenuButton(b.player, START), "second order accepted");
            a.player.closeContainer();
            r.step(40);
            require(a.done("first") && !a.done("batch") && !b.done("first"), "early batch or incorrect player");
            b.press(COLLECT);
            var registries = r.level.registryAccess();
            var saved = r.table.saveWithoutMetadata(registries);
            r.table.loadWithComponents(saved, registries);
            r.step(40);
            require(a.done("batch") && !a.done("automatic") && !b.done("first"), "lost order after reload or credited collector");
        }
        r.success();
    }

    @GameTest(template = "empty", templateNamespace = Disassembly.ID)
    public static void automaticSessionAndChosenOutput(GameTestHelper helper) {
        var r = new TestRig(helper);
        r.set(0, Items.STICK, 6);
        r.set(OUTPUT, Items.BAMBOO, 1);
        try (var a = new Operator(r); var b = new Operator(r)) {
            a.open();
            b.open();
            a.press(TOGGLE);
            r.step(45);
            require(!a.done("automatic"), "missing fuel counted");
            r.set(FUEL, Items.COAL, 1);
            r.step(39);
            b.press(TOGGLE);
            require(!a.done("first"), "cancelled automatic job counted");
            b.press(TOGGLE);
            r.signal(true);
            r.step(50);
            require(!b.done("automatic"), "redstone pause counted");
            r.signal(false);
            r.step(40);
            require(b.done("automatic") && !a.done("first") && !b.done("bamboo"), "wrong operator or stale output matched");
            b.press(TOGGLE);
            a.press(NEXT);
            a.press(TOGGLE);
            a.player.closeContainer();
            var registries = r.level.registryAccess();
            r.table.loadWithComponents(r.table.saveWithoutMetadata(registries), registries);
            r.step(80);
            require(a.done("bamboo") && a.done("automatic") && !a.done("batch") && !b.done("bamboo"), "automatic criteria mismatch");
            r.output(Items.BAMBOO, 5);
        }
        r.success();
    }

    @GameTest(template = "empty", templateNamespace = Disassembly.ID)
    public static void unownedAndOfflineOrdersStillFinish(GameTestHelper helper) {
        var r = new TestRig(helper);
        r.set(0, Items.CRAFTING_TABLE, 3);
        r.set(FUEL, Items.COAL, 1);
        try (var viewer = new Operator(r)) {
            viewer.open();
            try (var starter = new Operator(r)) {
                starter.open();
                starter.press(START);
                r.step(15);
            }
            r.step(25);
            r.output(Items.OAK_PLANKS, 4);
            require(!viewer.done("first"), "offline job credited to viewer");

            viewer.press(TOGGLE);
            r.step(10);
            var registries = r.level.registryAccess();
            var legacy = r.table.saveWithoutMetadata(registries);
            legacy.remove("Operator");
            legacy.getCompound("Order").remove("Completed");
            r.table.loadWithComponents(legacy, registries);
            r.step(30);
            r.output(Items.OAK_PLANKS, 8);
            require(!viewer.done("first"), "legacy order attributed to an unrelated player");
            viewer.press(TOGGLE);
            viewer.press(TOGGLE);
            r.step(40);
            r.output(Items.OAK_PLANKS, 12);
            require(viewer.done("automatic"), "new automatic session remained unowned");
        }
        r.success();
    }

    @GameTest(template = "empty", templateNamespace = Disassembly.ID)
    public static void extractingAndSplittingAreDistinct(GameTestHelper helper) {
        var r = new TestRig(helper);
        r.inv.setItem(0, r.sword());
        try (var p = new Operator(r)) {
            p.open();
            require(!p.player.containerMenu.clickMenuButton(p.player, START) && !p.done("extract"), "missing book counted");
            r.set(BOOKS, Items.BOOK, 2);
            p.press(START);
            r.step(40);
            require(p.done("extract") && !p.done("split"), "extraction did not match its own criterion");
            r.inv.setItem(0, r.inv.removeItem(SIZE - 1, 1));
            p.press(START);
            r.step(40);
            require(p.done("split") && !p.done("batch"), "splitting or independent manual jobs miscounted");
            r.output(Items.ENCHANTED_BOOK, 2);
        }
        r.success();
    }

    @GameTest(template = "empty", templateNamespace = Disassembly.ID)
    public static void fourWheelsAndLastTurn(GameTestHelper helper) {
        var r = new TestRig(helper);
        r.set(0, Items.CRAFTING_TABLE, 6);
        try (var p = new Operator(r)) {
            p.open();
            int xp = p.player.totalExperience;
            p.press(START);
            r.step(40);
            require(!p.done("last_turn") && !p.done("all_wheels"), "fresh iron wheel completed a challenge");
            var wheels = List.of(Disassembly.IRON.get(), Disassembly.STONE.get(), Disassembly.DIAMOND.get(), Disassembly.NETHERITE.get());
            for (var item : wheels) {
                var wheel = new ItemStack(item);
                wheel.setDamageValue(wheel.getMaxDamage() - 1);
                r.inv.setItem(WHEEL, wheel);
                p.press(START);
                r.step(item.wheel.ticks - 1);
                require(!p.done("all_wheels"), "duplicate or uncommitted wheel counted");
                r.step(1);
                require(p.done("last_turn") && p.progress("all_wheels").getCriterion(item.wheel.getSerializedName()).isDone(),
                        "missed breaking wheel " + item);
            }
            require(p.done("all_wheels") && p.player.totalExperience == xp + 50, "challenge reward");
            r.set(WHEEL, Disassembly.IRON.get(), 1);
            p.press(START);
            r.step(40);
            require(p.player.totalExperience == xp + 50, "duplicate challenge reward");
        }
        r.success();
    }
}
