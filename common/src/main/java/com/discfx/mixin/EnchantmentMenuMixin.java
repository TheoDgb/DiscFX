package com.discfx.mixin;

import com.discfx.DiscBlocks;
import com.discfx.DiscFx;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.EnchantmentMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.EnchantmentInstance;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;
import java.util.stream.Stream;

/**
 * Le menu d'enchantement vanilla, quand il est ouvert depuis une Table d'enchantement de disques :
 *  - il ne propose que les enchantements de disque (ceux du mod) ;
 *  - il reste ouvert (le vanilla le fermerait, car ce n'est pas une table d'enchantement).
 * Ouvert depuis une table d'enchantement normale, rien ne change.
 *
 * Sur les deux tables : une ligne qui n'a aucun enchantement à proposer (un disque sur la table
 * vanilla, une épée sur la table des disques) est vidée, au lieu de rester affichée sans pouvoir
 * être choisie.
 */
@Mixin(EnchantmentMenu.class)
public abstract class EnchantmentMenuMixin {
    @Shadow @Final private ContainerLevelAccess access;
    @Shadow @Final private RandomSource random;
    @Shadow @Final private DataSlot enchantmentSeed;
    @Shadow @Final public int[] costs;
    @Shadow @Final public int[] enchantClue;
    @Shadow @Final public int[] levelClue;

    private boolean discfx$isDiscTable() {
        return this.access.evaluate((level, pos) -> level.getBlockState(pos).is(DiscBlocks.DISC_ENCHANTING_TABLE), false);
    }

    @Inject(method = "getEnchantmentList", at = @At("RETURN"), cancellable = true)
    private void discfx$discEnchantments(RegistryAccess registryAccess, ItemStack stack, int slot, int cost,
                                         CallbackInfoReturnable<List<EnchantmentInstance>> cir) {
        if (!discfx$isDiscTable()) return;

        // Même tirage que la table vanilla (même graine), mais parmi les enchantements du mod
        this.random.setSeed(this.enchantmentSeed.get() + slot);
        Stream<Holder<Enchantment>> discEnchantments = registryAccess.lookupOrThrow(Registries.ENCHANTMENT)
                .listElements()
                .filter(h -> h.getRegisteredName().startsWith(DiscFx.MOD_ID + ":"))
                .map(h -> (Holder<Enchantment>) h);
        List<EnchantmentInstance> list = EnchantmentHelper.selectEnchantment(this.random, stack, cost, discEnchantments);
        if (stack.is(Items.BOOK) && list.size() > 1) {
            list.remove(this.random.nextInt(list.size()));
        }
        cir.setReturnValue(list);
    }

    @Inject(method = "slotsChanged", at = @At("TAIL"))
    private void discfx$hideEmptyOffers(Container container, CallbackInfo ci) {
        boolean changed = false;
        for (int i = 0; i < 3; i++) {
            if (this.costs[i] > 0 && this.enchantClue[i] < 0) {
                this.costs[i] = 0;
                this.levelClue[i] = -1;
                changed = true;
            }
        }
        if (changed) ((AbstractContainerMenu) (Object) this).broadcastChanges();
    }

    @Inject(method = "stillValid", at = @At("HEAD"), cancellable = true)
    private void discfx$stillValid(Player player, CallbackInfoReturnable<Boolean> cir) {
        if (discfx$isDiscTable()) {
            cir.setReturnValue(this.access.evaluate(
                    (level, pos) -> player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= 64.0,
                    true));
        }
    }
}
