package com.discfx;

import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

import java.util.Map;

/**
 * Le rythme du spectacle (durée d'un temps + décalage du premier temps).
 *
 * D'où vient le BPM, dans l'ordre :
 *  1. réglé sur le disque avec /discfx tempo (marche avec n'importe quel disque, même personnalisé) ;
 *  2. sinon, avec l'enchantement Tempo : la table ci-dessous (disques vanilla) ;
 *  3. sinon 120 BPM.
 *
 * ⚠ Les BPM de la table sont des ESTIMATIONS (pas des valeurs officielles) : corrige-les à l'oreille.
 * Astuce : lance le disque, compte les temps pendant 15 secondes et multiplie par 4.
 */
final class Tempo {
    static final String BPM_KEY = "discfx_bpm";
    static final String OFFSET_KEY = "discfx_offset";   // en secondes

    private static final double DEFAULT_BPM = 120.0;

    private static final Map<String, Double> BPM = Map.ofEntries(
            Map.entry("cat", 112.0),
            Map.entry("blocks", 110.0),
            Map.entry("chirp", 110.0),
            Map.entry("far", 105.0),
            Map.entry("mall", 115.0),
            Map.entry("mellohi", 90.0),
            Map.entry("stal", 105.0),
            Map.entry("strad", 94.0),
            Map.entry("ward", 107.0),
            Map.entry("wait", 114.0),
            Map.entry("pigstep", 85.0),
            Map.entry("otherside", 92.0),
            Map.entry("relic", 70.0),
            Map.entry("creator", 94.0),
            Map.entry("creator_music_box", 94.0),
            Map.entry("precipice", 100.0),
            Map.entry("tears", 95.0),
            Map.entry("lava_chicken", 120.0)
    );

    /** Durée d'un temps et décalage du premier temps, en ticks (20 ticks = 1 seconde). */
    record Rhythm(double periodTicks, int offsetTicks) {}

    private Tempo() {}

    static Rhythm of(ItemStack disc, DiscoEnchantments.Levels levels) {
        CompoundTag tag = disc.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        double customBpm = tag.getDoubleOr(BPM_KEY, 0.0);
        double offsetSeconds = tag.getDoubleOr(OFFSET_KEY, 0.0);

        double bpm;
        if (customBpm > 0) {
            bpm = customBpm;
        } else if (levels.tempo() > 0) {
            bpm = BPM.getOrDefault(DiscoEnchantments.discName(disc), DEFAULT_BPM);
        } else {
            bpm = DEFAULT_BPM;
        }
        return new Rhythm(1200.0 / bpm, (int) Math.round(Math.max(0, offsetSeconds) * 20.0));
    }

    /** Enregistre le BPM et le décalage sur le disque (commande /discfx tempo). */
    static void store(ItemStack disc, double bpm, double offsetSeconds) {
        CustomData.update(DataComponents.CUSTOM_DATA, disc, tag -> {
            tag.putDouble(BPM_KEY, bpm);
            tag.putDouble(OFFSET_KEY, offsetSeconds);
        });
    }

    /** Retire le BPM du disque. */
    static void clear(ItemStack disc) {
        CustomData.update(DataComponents.CUSTOM_DATA, disc, tag -> {
            tag.remove(BPM_KEY);
            tag.remove(OFFSET_KEY);
        });
    }
}
