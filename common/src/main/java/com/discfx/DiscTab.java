package com.discfx;

import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;

import java.util.Comparator;
import java.util.function.Consumer;
import java.util.List;

/**
 * Onglet créatif « DiscFX » : la table d'enchantement de disques, puis tous les livres
 * d'enchantement de disque, rangés enchantement par enchantement et niveau par niveau.
 * Fabric et NeoForge retirent ces livres de l'onglet vanilla « Ingrédients » (isDiscBook) ;
 * la recherche de l'inventaire créatif les trouve toujours, via l'onglet DiscFX.
 */
public final class DiscTab {
    /** Ordre d'affichage des livres (le même que dans le README). */
    private static final List<String> ORDER = List.of(
            DiscoEnchantments.DISCO, DiscoEnchantments.GLOOM, DiscoEnchantments.STROBE,
            DiscoEnchantments.SPOTLIGHT, DiscoEnchantments.DANCE_FLOOR, DiscoEnchantments.LASER,
            DiscoEnchantments.SMOKE, DiscoEnchantments.CONFETTI, DiscoEnchantments.GROOVE,
            DiscoEnchantments.EUPHORIA, DiscoEnchantments.MIST, DiscoEnchantments.PYRO,
            DiscoEnchantments.SHOCKWAVE, DiscoEnchantments.TESLA, DiscoEnchantments.EQUALIZER,
            DiscoEnchantments.AURORA, DiscoEnchantments.LIGHT_RAIN, DiscoEnchantments.HOLOGRAM,
            DiscoEnchantments.FIREFLIES, DiscoEnchantments.MOVING_HEADS, DiscoEnchantments.TEMPO);

    private DiscTab() {}

    public static final ResourceKey<CreativeModeTab> TAB_KEY =
            ResourceKey.create(Registries.CREATIVE_MODE_TAB, Identifier.fromNamespaceAndPath(DiscFx.MOD_ID, "discfx"));

    public static Component title() {
        return Component.translatable("itemGroup.discfx");
    }

    public static ItemStack icon() {
        return new ItemStack(DiscBlocks.DISC_ENCHANTING_TABLE_ITEM);
    }

    /**
     * Contenu de l'onglet (Fabric et NeoForge construisent l'onglet, le contenu est le même).
     * {@code output} ajoute un objet à l'onglet. (Le type vanilla CreativeModeTab.Output est
     * protégé ; seuls Fabric et NeoForge le rendent accessible, d'où ce simple Consumer.)
     */
    public static void fill(CreativeModeTab.ItemDisplayParameters parameters, Consumer<ItemStack> output) {
        output.accept(new ItemStack(DiscBlocks.DISC_ENCHANTING_TABLE_ITEM));
        parameters.holders().lookupOrThrow(Registries.ENCHANTMENT).listElements()
                .filter(h -> h.getRegisteredName().startsWith(DiscFx.MOD_ID + ":"))
                .sorted(Comparator.comparingInt(DiscTab::rank))
                .forEach(h -> {
                    for (int level = 1; level <= h.value().getMaxLevel(); level++) {
                        output.accept(book(h, level));
                    }
                });
    }

    /** Un livre enchanté qui ne contient que des enchantements du mod. */
    public static boolean isDiscBook(ItemStack stack) {
        if (!stack.is(Items.ENCHANTED_BOOK)) return false;
        ItemEnchantments stored = stack.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY);
        if (stored.isEmpty()) return false;
        for (Holder<Enchantment> h : stored.keySet()) {
            if (!h.getRegisteredName().startsWith(DiscFx.MOD_ID + ":")) return false;
        }
        return true;
    }

    private static int rank(Holder<Enchantment> h) {
        int i = ORDER.indexOf(h.getRegisteredName());
        return i < 0 ? ORDER.size() : i;     // un enchantement ajouté plus tard va à la fin
    }

    /** Un livre enchanté qui contient un seul enchantement. */
    private static ItemStack book(Holder<Enchantment> enchantment, int level) {
        ItemEnchantments.Mutable stored = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
        stored.set(enchantment, level);
        ItemStack book = new ItemStack(Items.ENCHANTED_BOOK);
        book.set(DataComponents.STORED_ENCHANTMENTS, stored.toImmutable());
        return book;
    }
}
