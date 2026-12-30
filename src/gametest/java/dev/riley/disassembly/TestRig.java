package dev.riley.disassembly;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;

import static dev.riley.disassembly.TableInventory.*;

final class TestRig {
    static final BlockPos CENTER = new BlockPos(3, 2, 3);
    final GameTestHelper helper;
    final ServerLevel level;
    final BlockPos pos;
    final TableEntity table;
    final TableInventory inv;

    TestRig(GameTestHelper helper) {
        this.helper = helper;
        level = helper.getLevel();
        pos = helper.absolutePos(CENTER);
        level.setBlockAndUpdate(pos, Disassembly.TABLE.get().defaultBlockState());
        table = (TableEntity) level.getBlockEntity(pos);
        require(table != null, "table entity missing");
        inv = table.inventory;
        set(WHEEL, Disassembly.IRON.get(), 1);
    }

    static void require(boolean ok, String message) {
        if (!ok) throw new IllegalStateException(message);
    }

    void set(int i, Item item, int count) { inv.setItem(i, new ItemStack(item, count)); }
    void clear(int i) { inv.setItem(i, ItemStack.EMPTY); }
    ItemStack at(int slot) { return inv.getItem(slot); }
    RecoveryPlan plan() { return table.view().plan(); }
    int wear() { return at(WHEEL).getDamageValue(); }
    void step(int ticks) {
        for (int i = 0; i < ticks; i++) TableEntity.serverTick(level, pos, level.getBlockState(pos), table);
    }
    void manual() { require(table.begin(false, null), "cannot start: " + table.view()); }
    void auto() { require(table.toggle(null), "cannot switch mode"); }
    void signal(boolean on) { level.setBlockAndUpdate(pos.west(), (on ? Blocks.REDSTONE_BLOCK : Blocks.AIR).defaultBlockState()); }
    void status(Status expected) { require(table.view().status() == expected, "expected " + expected + " but got " + table.view()); }
    void stack(int slot, Item item, int count) {
        var stack = at(slot);
        require(stack.is(item) && stack.getCount() == count, "slot " + slot + " expected " + count + " " + item + ", got " + stack);
    }
    void output(Item item, int count) {
        int found = 0;
        for (int i = OUTPUT; i < SIZE; i++) if (at(i).is(item)) found += at(i).getCount();
        require(found == count, "expected " + count + " " + item + ", got " + found + " in " + inv);
    }
    void emptyOutput() {
        for (int i = OUTPUT; i < SIZE; i++) clear(i);
    }
    ItemStack enchant(ItemStack stack, ResourceKey<Enchantment> enchantment, int levelValue) {
        stack.enchant(level.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(enchantment), levelValue);
        return stack;
    }
    ItemStack sword() {
        return enchant(enchant(new ItemStack(Items.IRON_SWORD), Enchantments.SHARPNESS, 4), Enchantments.UNBREAKING, 3);
    }
    int enchantLevel(ItemStack stack, ResourceKey<Enchantment> key) {
        return net.minecraft.world.item.enchantment.EnchantmentHelper.getEnchantmentsForCrafting(stack)
                .getLevel(level.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(key));
    }
    Player player() {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(pos.getX() + 1.5, pos.getY(), pos.getZ() + .5);
        player.containerMenu = table.createMenu(1, player.getInventory(), player);
        return player;
    }
    IItemHandler port(Direction face) {
        var port = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, face);
        require(port != null, "no port for " + face);
        return port;
    }
    void success() { helper.succeed(); }
}
