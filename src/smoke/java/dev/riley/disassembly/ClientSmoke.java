package dev.riley.disassembly;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.advancements.AdvancementsScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;

import static dev.riley.disassembly.TableInventory.*;
import static dev.riley.disassembly.TableMenu.*;

/** Runs in a dedicated development game directory with -PclientSmoke only. */
@EventBusSubscriber(modid = Disassembly.ID, value = Dist.CLIENT)
public final class ClientSmoke {
    private static final BlockPos POS = new BlockPos(8, 64, 8);
    private static int phase, ticks;
    private static String capture;
    private static CompletableFuture<Void> serverAction;
    private static final Path OUT = Path.of("verification");
    private static final List<String> ADVANCEMENTS = List.of("root", "first", "batch", "automatic", "extract",
            "split", "bamboo", "last_turn", "all_wheels");

    private static void next() {
        Disassembly.LOGGER.info("[TableSmoke] Completed step {}", phase++);
        ticks = 0;
    }

    private static void require(boolean ok, String reason) {
        if (!ok) throw new IllegalStateException("[TableSmoke] Step " + phase + " failed: " + reason);
    }

    private static void server(Minecraft mc, BiConsumer<ServerLevel, ServerPlayer> action) {
        var server = mc.getSingleplayerServer();
        var id = mc.player.getUUID();
        serverAction = CompletableFuture.runAsync(() -> action.accept(server.overworld(), server.getPlayerList().getPlayer(id)), server);
    }

    private static void checkModels(Minecraft mc) {
        var missing = mc.getModelManager().getMissingModel();
        var states = Disassembly.TABLE.get().getStateDefinition().getPossibleStates();
        require(states.size() == 40, "variant count");
        for (var state : states) {
            var model = mc.getBlockRenderer().getBlockModel(state);
            require(model != missing, "missing model: " + state);
            for (Direction side : Direction.values()) {
                var quads = model.getQuads(state, side, net.minecraft.util.RandomSource.create(12),
                        net.neoforged.neoforge.client.model.data.ModelData.EMPTY, null);
                require(!quads.isEmpty(), "missing face " + state + " / " + side);
                for (var quad : quads) require(!quad.getSprite().contents().name().getPath().equals("missingno"), "missing texture");
            }
        }
        for (var item : List.of(Disassembly.TABLE_ITEM.get(), Disassembly.STONE.get(), Disassembly.IRON.get(),
                Disassembly.DIAMOND.get(), Disassembly.NETHERITE.get())) {
            require(mc.getItemRenderer().getModel(new ItemStack(item), mc.level, mc.player, 0) != missing, "missing item " + item);
        }
        Disassembly.LOGGER.info("[TableSmoke] 40 block states, 240 face groups and 5 item models loaded");
    }

    private static void block(ServerLevel level, int x, int y, int z, Block block) {
        level.setBlock(POS.offset(x, y, z), block.defaultBlockState(), Block.UPDATE_CLIENTS);
    }

    private static void workshop(ServerLevel level, ServerPlayer player) {
        var rules = level.getGameRules();
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, level.getServer());
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, level.getServer());
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, level.getServer());
        level.setDayTime(3300);
        for (int x = -7; x <= 5; x++) for (int z = -7; z <= 5; z++) {
            block(level, x, -1, z, x == 3 || z == 3 ? Blocks.POLISHED_ANDESITE : Blocks.SPRUCE_PLANKS);
            if (x == 4 || z == 4) for (int y = 0; y <= 6; y++) {
                Block wall = y < 2 ? Blocks.STONE_BRICKS : Blocks.STRIPPED_SPRUCE_WOOD;
                if (y == 2 || y == 5) wall = Blocks.SPRUCE_PLANKS;
                if (x == z || x == -1 || z == -1) wall = Blocks.DARK_OAK_LOG;
                block(level, x, y, z, wall);
            }
        }
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
            block(level, x, -1, z, x == 0 || z == 0 ? Blocks.POLISHED_ANDESITE : Blocks.ANDESITE);
        }
        for (int i = -3; i <= 3; i++) {
            block(level, 3, 0, i, Blocks.BARREL);
            block(level, i, 0, 3, Blocks.BARREL);
        }
        for (int i = 0; i < 3; i++) {
            block(level, 3, 1, i + 1, Blocks.BOOKSHELF);
            block(level, i + 1, 1, 3, Blocks.BOOKSHELF);
        }
        block(level, 2, 0, -1, Blocks.CRAFTING_TABLE);
        block(level, 2, 1, -1, Blocks.LANTERN);
        block(level, -1, 0, 2, Blocks.BARREL);
        block(level, -1, 1, 2, Blocks.POTTED_FERN);
        block(level, 3, 2, 0, Blocks.LANTERN);
        block(level, 1, 2, 3, Blocks.LANTERN);
        block(level, 2, 0, 2, Blocks.CHEST);
        block(level, 0, 0, 0, Disassembly.TABLE.get());
        var table = (TableEntity)level.getBlockEntity(POS);
        table.inventory.setItem(WHEEL, new ItemStack(Disassembly.IRON.get()));
        table.inventory.setItem(0, new ItemStack(Items.CRAFTING_TABLE, 24));
        table.inventory.setItem(FUEL, new ItemStack(Items.COAL));
        table.toggle(null);
        player.teleportTo(level, 6.9, 64.0, 6.35, -36.66f, 22.7f);
    }

    private static void loadSword(ServerLevel level, ServerPlayer player) {
        var table = (TableEntity)level.getBlockEntity(POS);
        table.loadWithComponents(new CompoundTag(), level.registryAccess());
        var sword = new ItemStack(Items.IRON_SWORD);
        var enchants = level.registryAccess().registryOrThrow(Registries.ENCHANTMENT);
        sword.enchant(enchants.getHolderOrThrow(Enchantments.SHARPNESS), 4);
        sword.enchant(enchants.getHolderOrThrow(Enchantments.UNBREAKING), 3);
        table.inventory.setItem(0, sword);
        table.inventory.setItem(WHEEL, new ItemStack(Disassembly.IRON.get()));
        table.inventory.setItem(BOOKS, new ItemStack(Items.BOOK, 4));
        table.inventory.setItem(FUEL, new ItemStack(Items.COAL, 2));
        player.getInventory().setItem(0, new ItemStack(Items.BOOK, 12));
        player.getInventory().setItem(1, new ItemStack(Items.COAL, 8));
        player.getInventory().setChanged();
    }

    private static void prepareWheel(ServerLevel level, WheelItem item, int batches) {
        var table = (TableEntity)level.getBlockEntity(POS);
        table.loadWithComponents(new CompoundTag(), level.registryAccess());
        var wheel = new ItemStack(item);
        if (batches == 2) wheel.setDamageValue(wheel.getMaxDamage() - 2);
        table.inventory.setItem(WHEEL, wheel);
        table.inventory.setItem(0, new ItemStack(Items.OAK_SLAB, batches * 6));
    }

    private static void checkAdvancements(ServerLevel level, ServerPlayer player) {
        for (var name : ADVANCEMENTS) {
            var holder = level.getServer().getAdvancements().get(Disassembly.id("workshop/" + name));
            require(holder != null && player.getAdvancements().getOrStartProgress(holder).isDone(), "not earned: " + name);
        }
    }

    private static void showAdvancements(Minecraft mc) {
        var manager = mc.getConnection().getAdvancements();
        var root = manager.get(Disassembly.id("workshop/root"));
        if (root == null) return;
        // Supply deterministic mouse positions even when the virtual display has no pointer focus.
        var screen = new AdvancementsScreen(manager) {
            @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
                int x = 0, y = 0;
                if (phase >= 27 && !"advancements".equals(capture)) {
                    var node = manager.getTree().get(Disassembly.id("workshop/all_wheels"));
                    var challenge = getAdvancementWidget(node);
                    var start = getAdvancementWidget(node.root());
                    x = width / 2 + (challenge.getX() - start.getX()) / 2;
                    y = height / 2 + 4 + challenge.getY() - start.getY();
                }
                super.render(graphics, x, y, partialTick);
            }
        };
        mc.setScreen(screen);
        manager.setSelectedTab(root, true);
        for (var name : ADVANCEMENTS) {
            var node = manager.getTree().get(Disassembly.id("workshop/" + name));
            require(node != null && node.root().holder().equals(root) && screen.getAdvancementWidget(node) != null,
                    "missing workshop widget: " + name);
            var display = node.advancement().display().orElseThrow();
            require(!display.getTitle().getString().startsWith("advancements.")
                    && !display.getDescription().getString().startsWith("advancements."), "untranslated: " + name);
        }
        next();
    }

    private static void press(TableScreen screen, int x, int y) {
        int px = screen.getGuiLeft() + x, py = screen.getGuiTop() + y;
        require(screen.mouseClicked(px, py, 0), "button missed");
        screen.mouseReleased(px, py, 0);
    }

    private static void showCreativeTab(Minecraft mc) {
        var screen = new CreativeModeInventoryScreen(mc.player, mc.level.enabledFeatures(), false);
        mc.setScreen(screen);
        var tab = Disassembly.TAB.get();
        var page = screen.getCurrentPage();
        if (!page.getVisibleTabs().contains(tab)) {
            int nextX = screen.getGuiLeft() + 185, nextY = screen.getGuiTop() - 40;
            require(screen.mouseClicked(nextX, nextY, 0), "cannot change creative page");
            screen.mouseReleased(nextX, nextY, 0);
            page = screen.getCurrentPage();
        }
        require(page.getVisibleTabs().contains(tab), "creative tab missing");
        require(tab.getDisplayName().getString().equals("莱利的拆解台"), "creative tab title");
        require(tab.getIconItem().is(Disassembly.TABLE_ITEM.get()), "creative tab icon");
        int x = screen.getGuiLeft() + 27 * page.getColumn(tab) + 13;
        int y = screen.getGuiTop() + (page.isTop(tab) ? -16 : 152);
        require(screen.mouseClicked(x, y, 0) && screen.mouseReleased(x, y, 0), "cannot select creative tab");
        var expected = List.of(Disassembly.TABLE_ITEM.get(), Disassembly.STONE.get(), Disassembly.IRON.get(),
                Disassembly.DIAMOND.get(), Disassembly.NETHERITE.get());
        var menu = screen.getMenu();
        require(menu.items.size() == expected.size(), "creative tab item count");
        for (int i = 0; i < expected.size(); i++) {
            require(menu.getSlot(i).getItem().is(expected.get(i)), "creative tab slot " + i);
        }
        int itemX = screen.getGuiLeft() + 89, itemY = screen.getGuiTop() + 26;
        screen.mouseClicked(itemX, itemY, 0);
        screen.mouseReleased(itemX, itemY, 0);
        require(menu.getCarried().is(Disassembly.NETHERITE.get()), "cannot take creative item");
        menu.setCarried(ItemStack.EMPTY);
        GLFW.glfwSetCursorPos(mc.getWindow().getWindow(), 24, 24);
        next();
    }

    private static boolean collected(Minecraft mc, TableMenu menu, int expected, int expectedBooks) {
        // Slot contents and menu data are separate updates. Wait for both before checking totals.
        int books = mc.player.getInventory().countItem(Items.ENCHANTED_BOOK);
        boolean complete = !menu.hasOutput() && menu.bagNote() == expected && books == expectedBooks;
        if (!complete && ticks >= 100) {
            throw new IllegalStateException("[TableSmoke] Step " + phase + " collection mismatch: output="
                    + menu.hasOutput() + ", count=" + menu.bagNote() + "/" + expected + ", books=" + books + "/" + expectedBooks);
        }
        return complete;
    }

    private static void capture(String name) { capture = name; next(); }

    @SubscribeEvent
    public static void frame(RenderFrameEvent.Post event) throws IOException {
        if (capture == null) return;
        var mc = Minecraft.getInstance();
        try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            Files.createDirectories(OUT);
            image.writeToFile(OUT.resolve(capture + ".png"));
        }
        Disassembly.LOGGER.info("[TableSmoke] Captured {}", capture);
        capture = null;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) throws IOException {
        if (!Boolean.getBoolean("riley.smoke") || phase < 0) return;
        Minecraft mc = Minecraft.getInstance();
        ticks++;
        if (ticks == 160 || ticks % 600 == 0) Disassembly.LOGGER.info("[TableSmoke] Waiting at {} on {}", phase, mc.screen);
        require(ticks < 2500, "timeout on " + mc.screen);
        if (capture != null) return;
        if (serverAction != null) {
            if (!serverAction.isDone()) return;
            serverAction.join();
            serverAction = null;
        }
        if (mc.getOverlay() != null) return;
        if (phase == 0 && mc.screen instanceof TitleScreen && ticks > 15) {
            next();
            mc.options.hideGui = true;
            mc.options.fov().set(48);
            mc.options.guiScale().set(3);
            mc.resizeDisplay();
            var settings = new LevelSettings("Riley Workshop", GameType.CREATIVE, false, Difficulty.PEACEFUL,
                    true, new GameRules(), WorldDataConfiguration.DEFAULT);
            mc.createWorldOpenFlows().createFreshLevel("workshop-" + System.currentTimeMillis(), settings,
                    new WorldOptions(701L, false, false), access -> access.registryOrThrow(Registries.WORLD_PRESET)
                            .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), mc.screen);
            return;
        }
        if (mc.level == null || mc.player == null || mc.getSingleplayerServer() == null) return;
        mc.getToasts().clear();
        if (phase == 1 && mc.screen == null) {
            checkModels(mc);
            server(mc, ClientSmoke::workshop);
            next();
        } else if (phase == 2 && ticks > 80 && mc.level.getBlockState(POS).is(Disassembly.TABLE.get())
                && mc.level.getBlockState(POS).getValue(BlockStateProperties.LIT)) {
            capture("workshop");
        } else if (phase == 3) {
            server(mc, ClientSmoke::loadSword);
            next();
        } else if (phase == 4 && ticks >= 10) {
            mc.player.getInventory().selected = 8;
            var hit = new BlockHitResult(Vec3.atCenterOf(POS).add(0, 0, -0.5), Direction.NORTH, POS, false);
            require(mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, hit).consumesAction(), "cannot use block");
            next();
        }
        if (phase == 25 && mc.screen == null) {
            showAdvancements(mc);
        } else if (phase == 26 && mc.screen instanceof AdvancementsScreen && ticks >= 12) {
            capture("advancements");
        } else if (phase == 27 && mc.screen instanceof AdvancementsScreen && ticks >= 12) {
            capture("challenge");
        } else if (phase == 28) {
            showCreativeTab(mc);
        } else if (phase == 29 && mc.screen instanceof CreativeModeInventoryScreen && ticks >= 12) {
            capture("creative-tab");
        } else if (phase == 30) {
            String report = "PASS | 40 states, 240 face groups, 5 item models, right-click open, preview, manual sword, take all, book split, recipe choice, automatic work, stop, batch, 9 earned and rendered advancements, creative tab title/icon/5 ordered items/item pickup";
            Files.writeString(OUT.resolve("result.txt"), report);
            Disassembly.LOGGER.info("[TableSmoke] {}", report);
            phase = -1;
            mc.setScreen(null);
            mc.level.disconnect();
            mc.disconnect();
            mc.stop();
            return;
        }
        if (!(mc.screen instanceof TableScreen screen)) return;
        GLFW.glfwSetCursorPos(mc.getWindow().getWindow(), 24, 24);
        var menu = screen.getMenu();
        switch (phase) {
            case 5 -> {
                if (ticks < 15 || menu.getSlot(PREVIEW).getItem().getCount() != 2) return;
                require(menu.getSlot(PREVIEW + 9).getItem().get(DataComponents.STORED_ENCHANTMENTS).size() == 2, "combined book not visible");
                require(menu.status() == Status.READY && menu.cost() == 1 && menu.duration() == 40, "initial menu data");
                capture("table");
            }
            case 6 -> { press(screen, 34, 124); next(); }
            case 7 -> {
                if (!menu.getSlot(SIZE - 1).hasItem() || menu.remaining() != 0) return;
                require(menu.getSlot(OUTPUT).getItem().getCount() == 2 && menu.getSlot(OUTPUT + 1).getItem().is(Items.STICK), "wrong sword materials");
                require(menu.getSlot(WHEEL).getItem().getDamageValue() == 1 && menu.getSlot(FUEL).getItem().getCount() == 2, "wrong manual cost");
                require(menu.getSlot(BOOKS).getItem().getCount() == 3, "wrong book cost");
                capture("products");
            }
            case 8 -> { press(screen, 177, 124); next(); }
            case 9 -> {
                if (!collected(mc, menu, 4, 1)) return;
                for (int i = BAG; i < END; i++) {
                    if (menu.getSlot(i).getItem().is(Items.ENCHANTED_BOOK)) {
                        mc.gameMode.handleInventoryMouseClick(menu.containerId, i, 0, ClickType.QUICK_MOVE, mc.player);
                        next();
                        return;
                    }
                }
            }
            case 10 -> {
                if (ticks < 8 || !menu.getSlot(PREVIEW + 1).getItem().is(Items.ENCHANTED_BOOK)) return;
                require(menu.cost() == 1, "split cost");
                press(screen, 34, 124);
                next();
            }
            case 11 -> {
                if (!menu.getSlot(OUTPUT + 1).hasItem()) return;
                for (int i = 0; i < 2; i++) require(menu.getSlot(OUTPUT + i).getItem().get(DataComponents.STORED_ENCHANTMENTS).size() == 1, "not split");
                // Click as soon as the split books arrive, even before the next render.
                press(screen, 178, 124);
                next();
            }
            case 12 -> {
                if (!collected(mc, menu, 2, 2)) return;
                server(mc, (level, player) -> ((TableEntity)level.getBlockEntity(POS)).inventory.setItem(0, new ItemStack(Items.STICK, 16)));
                next();
            }
            case 13 -> {
                if (menu.choices() < 2 || ticks < 6) return;
                press(screen, 56, 101);
                next();
            }
            case 14 -> {
                if (!menu.getSlot(PREVIEW).getItem().is(Items.BAMBOO)) return;
                press(screen, 182, 14);
                next();
            }
            case 15 -> {
                if (!menu.automatic() || menu.progress() < 12 || !menu.hasOutput()) return;
                require(menu.heat() > 0 && menu.getSlot(OUTPUT).getItem().is(Items.BAMBOO), "automatic recipe or heat mismatch");
                capture("automatic");
            }
            case 16 -> { press(screen, 182, 14); next(); }
            case 17 -> {
                if (menu.automatic() || menu.remaining() != 0) return;
                require(menu.heat() > 0, "manual switch lost residual heat");
                server(mc, (level, player) -> prepareWheel(level, Disassembly.STONE.get(), 2));
                next();
            }
            case 18, 20, 22 -> {
                var wheel = phase == 18 ? Disassembly.STONE.get() : phase == 20 ? Disassembly.DIAMOND.get() : Disassembly.NETHERITE.get();
                if (!menu.getSlot(WHEEL).getItem().is(wheel) || menu.hasOutput() || menu.status() != Status.READY) return;
                mc.gameMode.handleInventoryButtonClick(menu.containerId, phase == 18 ? BATCH : START);
                next();
            }
            case 19, 21, 23 -> {
                if (!menu.hasOutput() || menu.remaining() != 0 || menu.getSlot(0).hasItem()) return;
                if (phase == 19) server(mc, (level, player) -> prepareWheel(level, Disassembly.DIAMOND.get(), 1));
                if (phase == 21) server(mc, (level, player) -> prepareWheel(level, Disassembly.NETHERITE.get(), 1));
                if (phase == 23) server(mc, ClientSmoke::checkAdvancements);
                next();
            }
            case 24 -> {
                mc.player.closeContainer();
                next();
            }
        }
    }
}
