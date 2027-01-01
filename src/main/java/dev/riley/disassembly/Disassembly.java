package dev.riley.disassembly;

import com.mojang.logging.LogUtils;
import net.minecraft.advancements.CriterionTrigger;
import net.minecraft.advancements.critereon.PlayerTrigger;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.event.TagsUpdatedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.slf4j.Logger;

import java.util.function.Supplier;

@Mod(Disassembly.ID)
public final class Disassembly {
    public static final String ID = "riley_disassembly";
    static final Logger LOGGER = LogUtils.getLogger();
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ID);
    private static final DeferredRegister<CreativeModeTab> CREATIVE_TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, ID);
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ID);
    private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, ID);
    private static final DeferredRegister<RecipeType<?>> TYPES = DeferredRegister.create(Registries.RECIPE_TYPE, ID);
    private static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS = DeferredRegister.create(Registries.RECIPE_SERIALIZER, ID);
    private static final DeferredRegister<CriterionTrigger<?>> TRIGGERS = DeferredRegister.create(Registries.TRIGGER_TYPE, ID);

    public static final DeferredBlock<TableBlock> TABLE = BLOCKS.register("disassembly_table", () ->
            new TableBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(3.0F, 6.0F)
                    .sound(SoundType.WOOD).lightLevel(state -> state.getValue(TableBlock.LIT) ? 11 : 0)));
    public static final DeferredItem<BlockItem> TABLE_ITEM = ITEMS.registerSimpleBlockItem(TABLE);
    public static final DeferredItem<WheelItem> STONE = wheel(Wheel.STONE);
    public static final DeferredItem<WheelItem> IRON = wheel(Wheel.IRON);
    public static final DeferredItem<WheelItem> DIAMOND = wheel(Wheel.DIAMOND);
    public static final DeferredItem<WheelItem> NETHERITE = wheel(Wheel.NETHERITE);
    public static final Supplier<CreativeModeTab> TAB = CREATIVE_TABS.register("disassembly", () ->
            CreativeModeTab.builder().title(Component.translatable("itemGroup.riley_disassembly"))
                    .icon(() -> TABLE_ITEM.get().getDefaultInstance())
                    .displayItems((parameters, output) -> {
                        output.accept(TABLE_ITEM);
                        output.accept(STONE);
                        output.accept(IRON);
                        output.accept(DIAMOND);
                        output.accept(NETHERITE);
                    }).build());
    public static final Supplier<BlockEntityType<TableEntity>> ENTITY = ENTITIES.register("disassembly_table", () ->
            BlockEntityType.Builder.of(TableEntity::new, TABLE.get()).build(null));
    public static final Supplier<MenuType<TableMenu>> MENU = MENUS.register("disassembly_table", () ->
            IMenuTypeExtension.create((id, inv, data) -> new TableMenu(id, inv, null)));
    static final Supplier<RecipeType<RecoveryRecipe>> RECOVERY = TYPES.register("disassembly", () ->
            RecipeType.simple(id("disassembly")));
    static final Supplier<RecipeSerializer<RecoveryRecipe>> SERIALIZER = SERIALIZERS.register("disassembly", RecoveryRecipe.Serializer::new);
    static final Supplier<PlayerTrigger> OPEN_TABLE = TRIGGERS.register("open_table", PlayerTrigger::new);
    static final Supplier<DisassemblyTrigger> DISASSEMBLE = TRIGGERS.register("disassemble", DisassemblyTrigger::new);

    public Disassembly(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        CREATIVE_TABS.register(bus);
        ENTITIES.register(bus);
        MENUS.register(bus);
        TYPES.register(bus);
        SERIALIZERS.register(bus);
        TRIGGERS.register(bus);
        bus.addListener(Disassembly::capabilities);
        bus.addListener(Disassembly::creativeTabs);
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> CraftingIndex.clear());
        NeoForge.EVENT_BUS.addListener((TagsUpdatedEvent event) -> {
            if (event.getUpdateCause() == TagsUpdatedEvent.UpdateCause.SERVER_DATA_LOAD) CraftingIndex.clear();
        });
    }

    public static ResourceLocation id(String name) {
        return ResourceLocation.fromNamespaceAndPath(ID, name);
    }

    private static DeferredItem<WheelItem> wheel(Wheel wheel) {
        return ITEMS.register(wheel.getSerializedName() + "_wheel", () -> new WheelItem(wheel));
    }

    private static void capabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, ENTITY.get(), TableEntity::port);
    }

    private static void creativeTabs(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) event.accept(TABLE_ITEM);
        if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
            event.accept(STONE);
            event.accept(IRON);
            event.accept(DIAMOND);
            event.accept(NETHERITE);
        }
    }
}
