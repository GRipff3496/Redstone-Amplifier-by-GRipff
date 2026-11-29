package net.gripff.amplifiermod;

import com.mojang.logging.LogUtils;
import net.gripff.amplifiermod.blocks.AmplifierBlock;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import org.slf4j.Logger;

// Marks this class as the mod's entry point. The id must match
// the one declared in mods.toml.
@Mod(AmplifierMod.MOD_ID)
public final class AmplifierMod {

    // Unique mod identifier, used to namespace all registrations ("amplifiermod:amplifier", etc.).
    public static final String MOD_ID = "amplifiermod";

    // SLF4J logger for mod diagnostics (loading, errors, etc.).
    private static final Logger LOGGER = LogUtils.getLogger();

    // Deferred registers for blocks and items. They queue registration calls
    // and execute them at the right point of Forge's registry lifecycle,
    // when vanilla registries are ready to accept new entries.
    public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, MOD_ID);
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, MOD_ID);

    /**
     * Registers the amplifier block itself.
     * The supplier is lazy — the block instance is only created when
     * the registry is actually populated.
     * Properties:
     *  - setId(...)  — explicitly links the block to its registry id (required for block states to serialize correctly);
     *  - noOcclusion() — the block doesn't fully occupy its volume (it's a thin slab),
     *                    so adjacent blocks shouldn't hide faces against it.
     */
    public static final RegistryObject<Block> AMPLIFIER_BLOCK = BLOCKS.register("amplifier",
            () -> new AmplifierBlock(BlockBehaviour.Properties.of().setId(BLOCKS.key("amplifier")).noOcclusion()));

    /**
     * Registers the BlockItem — the pickable/placeable item form of the block.
     * Holding a reference to the RegistryObject (not the block instance directly)
     * defers the lookup until registration is complete, avoiding nulls at class-load time.
     */
    public static final RegistryObject<Item> AMPLIFIER_ITEM = ITEMS.register("amplifier",
            () -> new BlockItem(AMPLIFIER_BLOCK.get(), new Item.Properties().setId(ITEMS.key("amplifier"))));

    public AmplifierMod(FMLJavaModLoadingContext context) {
        // The mod-specific event bus: events fired here are only delivered to this mod.
        var modBusGroup = context.getModBusGroup();

        // Attach both deferred registers to the mod event bus so they
        // subscribe to the registry events and register their entries on time.
        BLOCKS.register(modBusGroup);
        ITEMS.register(modBusGroup);

        // Register the config file (Config.SPEC) as a COMMON config —
        // it is loaded per-world (server side) and holds the multiplier values.
        context.registerConfig(ModConfig.Type.COMMON, Config.SPEC);

        // Subscribe to the creative tab build event, fired once when tabs are assembled,
        // to inject the item into the redstone blocks tab.
        BuildCreativeModeTabContentsEvent.BUS.addListener(AmplifierMod::addCreative);
    }

    /**
     * Adds the amplifier item to the creative menu.
     * It's placed right after the vanilla Comparator in the Redstone Blocks tab,
     * so players naturally find it among similar redstone components.
     * PARENT_AND_SEARCH_TABS means it shows both in the tab itself and in search results.
     */
    private static void addCreative(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.REDSTONE_BLOCKS) {
            event.getEntries().putAfter(new ItemStack(Items.COMPARATOR),
                    new ItemStack(AMPLIFIER_ITEM.get()),
                    CreativeModeTab.TabVisibility.PARENT_AND_SEARCH_TABS);
        }
    }
}
