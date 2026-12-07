package com.discfx;

import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.enchantment.Enchantable;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;

import java.util.HashMap;
import java.util.Map;

/**
 * Les enchantements de disque.
 *
 * Les enchantements eux-mêmes sont des fichiers JSON (data/discfx/enchantment/).
 * Ils se cumulent tous : un disque peut en avoir autant qu'on veut.
 */
public final class DiscoEnchantments {
    private static final String NS = DiscFx.MOD_ID + ":";

    public static final String DISCO = NS + "disco_ball";              // I : boule + faisceaux, II : + particules
    public static final String GLOOM = NS + "gloom";               // Pénombre : brouillard noir vanilla
    public static final String STROBE = NS + "strobe";             // Stroboscope
    public static final String SPOTLIGHT = NS + "spotlight";       // Projecteur
    public static final String DANCE_FLOOR = NS + "dance_floor";   // Piste de danse
    public static final String LASER = NS + "laser";               // Laser
    public static final String SMOKE = NS + "smoke";               // Fumigène
    public static final String CONFETTI = NS + "confetti";         // Confettis
    public static final String GROOVE = NS + "groove";             // Groove
    public static final String EUPHORIA = NS + "euphoria";         // Euphorie
    public static final String MIST = NS + "mist";                 // Brume
    public static final String PYRO = NS + "pyro";                 // Pyrotechnie
    public static final String SHOCKWAVE = NS + "shockwave";       // Onde de choc
    public static final String TESLA = NS + "tesla";               // Arcs électriques
    public static final String EQUALIZER = NS + "equalizer";       // Égaliseur
    public static final String AURORA = NS + "aurora";             // Aurore
    public static final String LIGHT_RAIN = NS + "light_rain";     // Pluie de lumière
    public static final String HOLOGRAM = NS + "hologram";         // Disque géant
    public static final String FIREFLIES = NS + "fireflies";       // Lucioles
    public static final String MOVING_HEADS = NS + "moving_heads"; // Projecteurs rotatifs
    public static final String TEMPO = NS + "tempo";               // Tempo (modifie le rythme des autres)

    /** Valeur d'enchantabilité donnée aux disques (comme une pioche en fer, environ). */
    private static final int DISC_ENCHANTABILITY = 14;

    private DiscoEnchantments() {}

    /** Les niveaux de nos enchantements sur un disque (0 = absent). */
    public record Levels(Map<String, Integer> map) {
        public int get(String id) { return map.getOrDefault(id, 0); }

        public int disco() { return get(DISCO); }
        public int gloom() { return get(GLOOM); }
        public int strobe() { return get(STROBE); }
        public int spotlight() { return get(SPOTLIGHT); }
        public int danceFloor() { return get(DANCE_FLOOR); }
        public int laser() { return get(LASER); }
        public int smoke() { return get(SMOKE); }
        public int confetti() { return get(CONFETTI); }
        public int groove() { return get(GROOVE); }
        public int euphoria() { return get(EUPHORIA); }
        public int mist() { return get(MIST); }
        public int pyro() { return get(PYRO); }
        public int shockwave() { return get(SHOCKWAVE); }
        public int tesla() { return get(TESLA); }
        public int equalizer() { return get(EQUALIZER); }
        public int aurora() { return get(AURORA); }
        public int lightRain() { return get(LIGHT_RAIN); }
        public int hologram() { return get(HOLOGRAM); }
        public int fireflies() { return get(FIREFLIES); }
        public int movingHeads() { return get(MOVING_HEADS); }
        public int tempo() { return get(TEMPO); }

        /** true si au moins un enchantement d'effet est présent (Tempo seul ne fait rien). */
        public boolean any() {
            for (Map.Entry<String, Integer> e : map.entrySet()) {
                if (!e.getKey().equals(TEMPO) && e.getValue() > 0) return true;
            }
            return false;
        }

        public Levels withoutDisco() {
            Map<String, Integer> copy = new HashMap<>(map);
            copy.remove(DISCO);
            return new Levels(copy);
        }
    }

    /** Lit tous les enchantements du mod présents sur le disque. */
    public static Levels read(ItemStack stack) {
        Map<String, Integer> map = new HashMap<>();
        if (stack != null && !stack.isEmpty()) {
            ItemEnchantments enchantments = stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);
            for (Object2IntMap.Entry<Holder<Enchantment>> entry : enchantments.entrySet()) {
                String id = entry.getKey().getRegisteredName();
                if (id.startsWith(NS)) map.put(id, entry.getIntValue());
            }
        }
        return new Levels(map);
    }

    /**
     * Les disques doivent être "enchantables" pour que la table d'enchantement de disques leur
     * propose quelque chose. Fabric et NeoForge ajoutent ce composant aux disques au démarrage.
     */
    public static Enchantable discEnchantable() {
        return new Enchantable(DISC_ENCHANTABILITY);
    }

    /** Disques vanilla (identifiant "music_disc_..."). */
    public static boolean isMusicDisc(Item item) {
        return BuiltInRegistries.ITEM.getKey(item).getPath().startsWith("music_disc_");
    }

    /** Niveau de l'enchantement {@code id} sur l'objet (0 s'il ne l'a pas). */
    public static int level(ItemStack stack, String id) {
        return read(stack).get(id);
    }

    /** Identifiant court du disque ("pigstep", "cat"...), pour la table de tempo. */
    public static String discName(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return "";
        String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
        return path.startsWith("music_disc_") ? path.substring("music_disc_".length()) : path;
    }
}
