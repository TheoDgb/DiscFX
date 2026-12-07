package com.discfx;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.EnchantmentMenu;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EnchantingTableBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * La Table d'enchantement de disques : exactement le fonctionnement de la table d'enchantement vanilla
 * (bibliothèques autour, lapis, coût en niveaux, 3 propositions), mais elle ne propose
 * QUE les enchantements de disque (voir mixin/EnchantmentMenuMixin).
 */
public class DiscEnchantingTableBlock extends EnchantingTableBlock {

    public DiscEnchantingTableBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MenuProvider getMenuProvider(BlockState state, Level level, BlockPos pos) {
        return new SimpleMenuProvider(
                (id, inventory, player) -> new EnchantmentMenu(id, inventory, ContainerLevelAccess.create(level, pos)),
                Component.translatable("container.discfx.disc_enchanting_table"));
    }
}
