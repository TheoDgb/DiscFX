package com.discfx;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;

/**
 * Les blocs du mod. Fabric et NeoForge les inscrivent chacun à leur façon, à partir des
 * méthodes ci-dessous, puis remplissent les champs.
 */
public final class DiscBlocks {
    public static final Identifier TABLE_ID = Identifier.fromNamespaceAndPath(DiscFx.MOD_ID, "disc_enchanting_table");
    public static final ResourceKey<Block> TABLE_BLOCK_KEY = ResourceKey.create(Registries.BLOCK, TABLE_ID);
    public static final ResourceKey<Item> TABLE_ITEM_KEY = ResourceKey.create(Registries.ITEM, TABLE_ID);
    /** Le bloc-entité de la table d'enchantement vanilla, réutilisé par notre table (avec son livre qui flotte). */
    public static final ResourceKey<BlockEntityType<?>> ENCHANTING_TABLE_BE =
            ResourceKey.create(Registries.BLOCK_ENTITY_TYPE, Identifier.withDefaultNamespace("enchanting_table"));

    public static Block DISC_ENCHANTING_TABLE;
    public static Item DISC_ENCHANTING_TABLE_ITEM;

    private DiscBlocks() {}

    /** Même propriétés que la table d'enchantement (dureté, outil, lumière...). */
    public static Block createTable() {
        return new DiscEnchantingTableBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.ENCHANTING_TABLE).setId(TABLE_BLOCK_KEY));
    }

    public static Item createTableItem(Block table) {
        return new BlockItem(table, new Item.Properties().setId(TABLE_ITEM_KEY).useBlockDescriptionPrefix());
    }
}
