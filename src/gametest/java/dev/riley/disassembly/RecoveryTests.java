package dev.riley.disassembly;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SmithingRecipeInput;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;

import java.util.List;

import static dev.riley.disassembly.TestRig.require;
import static dev.riley.disassembly.TableInventory.*;

@GameTestHolder(Disassembly.ID)
@PrefixGameTestTemplate(false)
public final class RecoveryTests {
    @GameTest(template = "empty", templateNamespace = Disassembly.ID)
    public static void swordToBookAndSplit(GameTestHelper helper) {
        var r = new TestRig(helper);
        var sword = r.sword();
        r.inv.setItem(0, sword.copy());
        r.set(BOOKS, Items.BOOK, 2);
        r.set(FUEL, Items.COAL, 2);
        r.signal(true);
        var preview = r.plan().preview();
        require(preview.get(0).is(Items.IRON_INGOT) && preview.get(0).getCount() == 2, "wrong iron preview");
        require(preview.get(1).is(Items.STICK) && preview.get(9).is(Items.ENCHANTED_BOOK), "wrong preview layout");
        r.manual();
        r.step(39);
        require(ItemStack.matches(r.at(0), sword) && r.wear() == 0 && r.at(OUTPUT).isEmpty(), "spent early");
        r.step(1);
        require(r.at(0).isEmpty() && r.wear() == 1 && r.table.heat() == 0, "incorrect cost");
        r.stack(BOOKS, Items.BOOK, 1);
        r.stack(FUEL, Items.COAL, 2);
        for (int i = 0; i < 10; i++) require(ItemStack.matches(preview.get(i), r.at(OUTPUT + i)), "preview mismatch " + i);
        var book = r.inv.removeItem(SIZE - 1, 1);
        require(r.enchantLevel(book, Enchantments.SHARPNESS) == 4 && r.enchantLevel(book, Enchantments.UNBREAKING) == 3,
                "enchantments changed");
        r.inv.setItem(0, book);
        r.manual();
        r.step(40);
        r.output(Items.ENCHANTED_BOOK, 2);
        require(r.at(BOOKS).isEmpty() && r.wear() == 2, "split cost");
        r.inv.setItem(0, r.inv.removeItem(OUTPUT + 2, 1));
        r.status(Status.SINGLE_ENCHANTMENT);
        require(!r.table.begin(false, null), "split one enchantment");
        r.success();
    }

    @GameTest(template = "empty", templateNamespace = Disassembly.ID)
    public static void threeEnchantsAndMissingBooks(GameTestHelper helper) {
        var r = new TestRig(helper);
        ItemStack book = new ItemStack(Items.ENCHANTED_BOOK);
        book.set(DataComponents.STORED_ENCHANTMENTS, r.sword().get(DataComponents.ENCHANTMENTS));
        var entries = new ItemEnchantments.Mutable(book.get(DataComponents.STORED_ENCHANTMENTS));
        entries.set(r.level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)
                .getHolderOrThrow(Enchantments.MENDING), 1);
        book.set(DataComponents.STORED_ENCHANTMENTS, entries.toImmutable());
        r.inv.setItem(0, book.copy());
        r.set(BOOKS, Items.BOOK, 1);
        r.status(Status.NEED_BOOKS);
        require(!r.table.begin(false, null) && r.plan().books() == 2 && ItemStack.matches(book, r.at(0)), "partial book loss");
        r.set(BOOKS, Items.BOOK, 2);
        r.manual();
        r.step(40);
        r.output(Items.ENCHANTED_BOOK, 3);
        require(r.wear() == 1 && r.at(BOOKS).isEmpty(), "wrong book cost");
        int sum = 0;
        for (int i = OUTPUT; i < OUTPUT + 3; i++) {
            var split = r.at(i);
            require(split.get(DataComponents.STORED_ENCHANTMENTS).size() == 1, "not a single book");
            sum += r.enchantLevel(split, Enchantments.SHARPNESS) * 100
                    + r.enchantLevel(split, Enchantments.UNBREAKING) * 10 + r.enchantLevel(split, Enchantments.MENDING);
        }
        require(sum == 431, "levels changed " + sum);
        r.success();
    }

    @GameTest(template = "empty", templateNamespace = Disassembly.ID)
    public static void proportionalDurability(GameTestHelper helper) {
        var r = new TestRig(helper);
        var armor = new ItemStack(Items.IRON_CHESTPLATE);
        armor.setDamageValue(armor.getMaxDamage() / 2);
        r.inv.setItem(0, armor);
        r.manual();
        r.step(40);
        r.output(Items.IRON_INGOT, 4);
        var pick = new ItemStack(Items.IRON_PICKAXE);
        pick.setDamageValue(pick.getMaxDamage() / 2);
        r.inv.setItem(0, pick);
        r.manual();
        r.step(40);
        r.output(Items.IRON_INGOT, 5);
        r.output(Items.STICK, 1);
        r.success();
    }

    @GameTest(template = "empty", templateNamespace = Disassembly.ID)
    public static void onePointTool(GameTestHelper helper) {
        var r = new TestRig(helper);
        var pick = new ItemStack(Items.IRON_PICKAXE);
        pick.setDamageValue(pick.getMaxDamage() - 1);
        r.inv.setItem(0, pick.copy());
        r.status(Status.WORN_OUT);
        require(!r.table.begin(false, null) && ItemStack.matches(r.at(0), pick), "destroyed tool");
        r.inv.setItem(0, r.enchant(pick.copy(), Enchantments.UNBREAKING, 3));
        r.set(BOOKS, Items.BOOK, 1);
        r.manual();
        r.step(40);
        require(ItemStack.matches(pick, r.at(OUTPUT)), "wrong item or durability after stripping");
        require(r.enchantLevel(r.at(SIZE - 1), Enchantments.UNBREAKING) == 3, "no stored enchantment");
        r.output(Items.IRON_INGOT, 0);
        r.output(Items.STICK, 0);
        r.success();
    }

    @GameTest(template = "empty", templateNamespace = Disassembly.ID)
    public static void smithingIsNotCrafting(GameTestHelper helper) {
        var r = new TestRig(helper);
        var sword = new ItemStack(Items.NETHERITE_SWORD);
        sword.setDamageValue(375);
        r.inv.setItem(0, sword.copy());
        r.status(Status.NO_RECIPE);
        r.inv.setItem(0, r.enchant(sword.copy(), Enchantments.VANISHING_CURSE, 1));
        r.set(BOOKS, Items.BOOK, 1);
        r.manual();
        r.step(40);
        require(ItemStack.matches(sword, r.at(OUTPUT)), "smithing output or damage was altered");
        r.output(Items.NETHERITE_INGOT, 0);
        require(r.enchantLevel(r.at(SIZE - 1), Enchantments.VANISHING_CURSE) == 1, "curse dropped");
        r.success();
    }

    @GameTest(template = "empty", templateNamespace = Disassembly.ID)
    public static void cakeAndSlab(GameTestHelper helper) {
        var r = new TestRig(helper);
        r.set(0, Items.CAKE, 1);
        r.manual();
        r.step(40);
        r.output(Items.MILK_BUCKET, 0);
        r.output(Items.BUCKET, 0);
        r.output(Items.WHEAT, 3);
        r.output(Items.SUGAR, 2);
        r.output(Items.EGG, 1);
        r.set(0, Items.OAK_SLAB, 8);
        r.manual();
        r.step(40);
        r.stack(0, Items.OAK_SLAB, 2);
        r.status(Status.PARTIAL);
        r.output(Items.OAK_PLANKS, 3);
        r.success();
    }

    @GameTest(template = "empty", templateNamespace = Disassembly.ID)
    public static void protectedStorageAndUnknownComponents(GameTestHelper helper) {
        var r = new TestRig(helper);
        var box = new ItemStack(Items.SHULKER_BOX);
        box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(new ItemStack(Items.IRON_INGOT, 8))));
        r.inv.setItem(0, box.copy());
        r.status(Status.CONTAINER);
        require(!r.table.begin(false, null) && ItemStack.matches(r.at(0), box), "nonempty box consumed");
        var data = new CompoundTag();
        data.putString("inventory", "opaque");
        var unknown = new ItemStack(Items.CHEST);
        unknown.set(DataComponents.BLOCK_ENTITY_DATA, CustomData.of(data));
        r.inv.setItem(0, unknown);
        r.status(Status.UNKNOWN_CONTAINER);
        var tagged = new ItemStack(Items.IRON_SWORD);
        tagged.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
        r.inv.setItem(0, tagged);
        r.status(Status.EXTRA_DATA);
        r.set(0, Items.SHULKER_BOX, 1);
        r.manual();
        r.step(40);
        r.output(Items.SHULKER_SHELL, 2);
        r.output(Items.CHEST, 1);
        r.success();
    }

    @GameTest(template = "empty", templateNamespace = Disassembly.ID)
    public static void packOverridesAndShapeless(GameTestHelper helper) {
        var r = new TestRig(helper);
        r.set(0, Items.STONE_BUTTON, 1);
        r.status(Status.DISABLED);
        r.set(0, Items.AMETHYST_SHARD, 3);
        r.manual();
        r.step(40);
        r.stack(0, Items.AMETHYST_SHARD, 1);
        r.output(Items.FLINT, 3);
        var tagged = new ItemStack(Items.ECHO_SHARD);
        var tag = new CompoundTag();
        tag.putInt("test", 1);
        tagged.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        r.inv.setItem(0, tagged);
        r.manual();
        r.step(40);
        r.output(Items.CLAY_BALL, 2);
        r.set(0, Items.PRISMARINE_CRYSTALS, 2);
        r.manual();
        r.step(40);
        r.output(Items.BRICK, 2);
        r.output(Items.IRON_NUGGET, 1);
        r.success();
    }

    @GameTest(template = "empty", templateNamespace = Disassembly.ID)
    public static void outputCountLimitAndStackSplitting(GameTestHelper helper) {
        var r = new TestRig(helper);
        r.set(0, Items.GHAST_TEAR, 1);
        r.manual();
        r.step(40);
        r.stack(OUTPUT, Items.CLAY_BALL, 64);
        r.stack(OUTPUT + 1, Items.CLAY_BALL, 4);
        r.emptyOutput();
        var flint = r.enchant(new ItemStack(Items.FLINT), Enchantments.UNBREAKING, 1);
        r.inv.setItem(0, flint.copy());
        r.status(Status.TOO_MANY);
        require(!r.table.begin(false, null) && ItemStack.matches(r.at(0), flint), "truncated eleven outputs");
        r.set(0, Items.FLINT, 1);
        r.manual();
        r.step(40);
        r.output(Items.IRON_SWORD, 10);
        r.success();
    }

    @GameTest(template = "empty", templateNamespace = Disassembly.ID)
    public static void craftTableAndAllWheels(GameTestHelper helper) {
        var r = new TestRig(helper);
        var iron = new ItemStack(Items.IRON_INGOT);
        var grid = CraftingInput.of(3, 3, List.of(new ItemStack(Items.BIRCH_PLANKS), iron, new ItemStack(Items.CRIMSON_PLANKS),
                iron, new ItemStack(Items.CRAFTING_TABLE), iron, new ItemStack(Items.OAK_PLANKS), iron, new ItemStack(Items.SPRUCE_PLANKS)));
        var manager = r.level.getRecipeManager();
        require(manager.getRecipeFor(RecipeType.CRAFTING, grid, r.level).orElseThrow().value()
                .assemble(grid, r.level.registryAccess()).is(Disassembly.TABLE_ITEM.get()), "mixed planks failed");
        var wheels = List.of(Disassembly.STONE.get(), Disassembly.IRON.get(), Disassembly.DIAMOND.get());
        var ingredients = List.of(Items.COBBLESTONE, Items.IRON_INGOT, Items.DIAMOND);
        for (int i = 0; i < wheels.size(); i++) {
            var mat = new ItemStack(ingredients.get(i));
            var empty = ItemStack.EMPTY;
            var wheel = CraftingInput.of(3, 3, List.of(empty, mat, empty, mat, new ItemStack(Items.STICK), mat, empty, mat, empty));
            require(manager.getRecipeFor(RecipeType.CRAFTING, wheel, r.level).orElseThrow().value()
                    .assemble(wheel, r.level.registryAccess()).is(wheels.get(i)), "wheel " + i);
        }
        var base = new ItemStack(Disassembly.DIAMOND.get());
        base.setDamageValue(127);
        var upgrade = new SmithingRecipeInput(new ItemStack(Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE), base, new ItemStack(Items.NETHERITE_INGOT));
        var upgraded = manager.getRecipeFor(RecipeType.SMITHING, upgrade, r.level).orElseThrow().value().assemble(upgrade, r.level.registryAccess());
        require(upgraded.is(Disassembly.NETHERITE.get()) && upgraded.getMaxDamage() == 1024 && upgraded.getDamageValue() == 127, "smithing failed");
        r.success();
    }
}
