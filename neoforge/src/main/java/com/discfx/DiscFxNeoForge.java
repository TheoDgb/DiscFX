package com.discfx;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BlockEntityTypeAddBlocksEvent;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.ModifyDefaultComponentsEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * Point d'entrée NeoForge : branche le code commun sur les événements de NeoForge.
 *
 * Suivi des jukebox : NeoForge n'a pas d'événement de chargement des block entities ; c'est le
 * mixin JukeboxBlockEntityMixin (onLoad) qui signale chaque jukebox à DiscoManager.
 */
@Mod(DiscFx.MOD_ID)
public class DiscFxNeoForge {

    public DiscFxNeoForge(IEventBus modBus) {
        // --- Bus du mod : inscriptions et données ---------------------------------------
        modBus.addListener(RegisterEvent.class, event -> {
            event.register(Registries.BLOCK, DiscBlocks.TABLE_ID, () -> {
                DiscBlocks.DISC_ENCHANTING_TABLE = DiscBlocks.createTable();
                return DiscBlocks.DISC_ENCHANTING_TABLE;
            });
            event.register(Registries.ITEM, DiscBlocks.TABLE_ID, () -> {
                DiscBlocks.DISC_ENCHANTING_TABLE_ITEM = DiscBlocks.createTableItem(DiscBlocks.DISC_ENCHANTING_TABLE);
                return DiscBlocks.DISC_ENCHANTING_TABLE_ITEM;
            });
            event.register(Registries.CREATIVE_MODE_TAB, DiscTab.TAB_KEY.identifier(), () -> CreativeModeTab.builder()
                    .title(DiscTab.title())
                    .icon(DiscTab::icon)
                    .displayItems((parameters, output) -> DiscTab.fill(parameters, output::accept))
                    .build());
        });

        // La table réutilise le bloc-entité de la table d'enchantement vanilla
        modBus.addListener(BlockEntityTypeAddBlocksEvent.class, event ->
                event.modify(DiscBlocks.ENCHANTING_TABLE_BE, DiscBlocks.DISC_ENCHANTING_TABLE));

        // Les disques vanilla deviennent enchantables
        modBus.addListener(ModifyDefaultComponentsEvent.class, event -> event.modifyMatching(
                (item, components) -> DiscoEnchantments.isMusicDisc(item),
                (components, context, item) -> components.set(DataComponents.ENCHANTABLE, DiscoEnchantments.discEnchantable())));

        // Onglets créatifs : la table aussi dans "Blocs fonctionnels", livres de disque retirés de "Ingrédients"
        modBus.addListener(BuildCreativeModeTabContentsEvent.class, event -> {
            if (event.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) {
                event.accept(DiscBlocks.DISC_ENCHANTING_TABLE_ITEM);
            } else if (event.getTabKey() == CreativeModeTabs.INGREDIENTS) {
                event.removeIf(DiscTab::isDiscBook, CreativeModeTab.TabVisibility.PARENT_AND_SEARCH_TABS);
            }
        });

        // --- Bus du jeu : commandes, ticks, cycle de vie --------------------------------
        NeoForge.EVENT_BUS.addListener(RegisterCommandsEvent.class, event -> DiscoCommands.register(event.getDispatcher()));
        NeoForge.EVENT_BUS.addListener(LevelTickEvent.Post.class, event -> {
            if (event.getLevel() instanceof ServerLevel level) DiscoManager.tickLevel(level);
        });
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> DiscoManager.tickServer(event.getServer()));
        NeoForge.EVENT_BUS.addListener(ServerStartedEvent.class, event -> DiscoManager.onServerStarted());
        NeoForge.EVENT_BUS.addListener(ServerStoppingEvent.class, event -> DiscoManager.stopAll());

        DiscFx.LOGGER.info("DiscFX (NeoForge) prêt à faire la fête !");
    }
}
