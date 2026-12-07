package com.discfx;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerBlockEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.item.v1.DefaultItemComponentEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.level.block.entity.JukeboxBlockEntity;

/**
 * Point d'entrée Fabric : branche le code commun sur les événements de Fabric API.
 *
 * Suivi des jukebox : on garde la liste des jukebox chargés (événements de chargement /
 * déchargement des block entities), et à chaque tick DiscoManager regarde lesquels jouent.
 */
public class DiscFxFabric implements ModInitializer {

    @Override
    public void onInitialize() {
        // Jukebox chargés / déchargés
        ServerBlockEntityEvents.BLOCK_ENTITY_LOAD.register((blockEntity, level) -> {
            if (blockEntity instanceof JukeboxBlockEntity jukebox) DiscoManager.track(level, jukebox);
        });
        ServerBlockEntityEvents.BLOCK_ENTITY_UNLOAD.register((blockEntity, level) -> {
            if (blockEntity instanceof JukeboxBlockEntity jukebox) DiscoManager.untrack(level, jukebox);
        });

        // Ticks et cycle de vie du serveur
        ServerTickEvents.END_LEVEL_TICK.register(DiscoManager::tickLevel);
        ServerTickEvents.END_SERVER_TICK.register(DiscoManager::tickServer);
        ServerLifecycleEvents.SERVER_STARTED.register(server -> DiscoManager.onServerStarted());
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> DiscoManager.stopAll());

        // Commandes /discfx
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                DiscoCommands.register(dispatcher));

        // Les disques vanilla deviennent enchantables
        DefaultItemComponentEvents.MODIFY.register(context -> context.modify(
                DiscoEnchantments::isMusicDisc,
                (builder, item) -> builder.set(DataComponents.ENCHANTABLE, DiscoEnchantments.discEnchantable())));

        // La table d'enchantement de disques
        DiscBlocks.DISC_ENCHANTING_TABLE = Registry.register(BuiltInRegistries.BLOCK, DiscBlocks.TABLE_BLOCK_KEY, DiscBlocks.createTable());
        DiscBlocks.DISC_ENCHANTING_TABLE_ITEM = Registry.register(BuiltInRegistries.ITEM, DiscBlocks.TABLE_ITEM_KEY,
                DiscBlocks.createTableItem(DiscBlocks.DISC_ENCHANTING_TABLE));
        // (même appel que dans la version Fabric seule, qui fonctionnait)
        BuiltInRegistries.BLOCK_ENTITY_TYPE.getValue(Identifier.withDefaultNamespace("enchanting_table"))
                .addValidBlock(DiscBlocks.DISC_ENCHANTING_TABLE);

        // Onglet créatif DiscFX ; la table est aussi dans "Blocs fonctionnels",
        // et les livres de disque sont retirés de "Ingrédients"
        CreativeModeTab tab = FabricCreativeModeTab.builder()
                .title(DiscTab.title())
                .icon(DiscTab::icon)
                .displayItems((parameters, output) -> DiscTab.fill(parameters, output::accept))
                .build();
        Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, DiscTab.TAB_KEY, tab);
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS)
                .register(output -> output.accept(DiscBlocks.DISC_ENCHANTING_TABLE_ITEM));
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.INGREDIENTS).register(output -> {
            output.getDisplayStacks().removeIf(DiscTab::isDiscBook);
            output.getSearchTabStacks().removeIf(DiscTab::isDiscBook);
        });

        DiscFx.LOGGER.info("DiscFX (Fabric) prêt à faire la fête !");
    }
}
