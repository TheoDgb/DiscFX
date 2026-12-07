package com.discfx;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.JukeboxBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Effets de scène : Pyrotechnie, Onde de choc, Arcs électriques, Égaliseur, Aurore,
 * Pluie de lumière, Disque géant, Lucioles, Projecteurs rotatifs.
 * Chaque effet ne fait rien si son enchantement est absent du disque.
 */
final class StageEffects {

    // --- Réglages ------------------------------------------------------------------------

    private static final double PYRO_RING = 3.0;              // rayon du cercle des jets de flammes
    private static final int PYRO_JET_TICKS = 6;

    private static final double SHOCK_MAX_RADIUS = 9.0;       // portée de l'onde de choc
    private static final int SHOCK_TICKS = 18;                // durée d'une onde
    private static final int SHOCK_COLOR = 0xB0E0FF;

    private static final int TESLA_RANGE = 6;                 // portée des arcs électriques (blocs)

    private static final int EQ_BARS_1 = 8, EQ_BARS_2 = 12;
    private static final double EQ_RING_1 = 3.0, EQ_RING_2 = 4.0;
    private static final double EQ_MAX_1 = 2.5, EQ_MAX_2 = 4.0;   // hauteur max des barres
    private static final float EQ_WIDTH = 4.0f;               // ~ un demi-bloc de large

    private static final int AURORA_CURTAINS = 3;
    private static final float AURORA_LENGTH = 14f, AURORA_HEIGHT = 3f;

    private static final double RAIN_RADIUS = 6.0;
    private static final double FIREFLY_RADIUS = 6.0;

    private static final double HEADS_RADIUS = 5.0;           // distance des projecteurs au jukebox
    private static final float HEADS_WIDTH = 3.0f;
    private static final double HEADS_RANGE = 20.0;

    // --- État -----------------------------------------------------------------------------

    private final DiscoShow show;
    private final DiscoEnchantments.Levels lv;

    private final List<Vec3> pyroJets = new ArrayList<>();
    private int pyroLeft;

    private static final class Wave { int start; final Set<UUID> pushed = new HashSet<>(); }
    private final List<Wave> waves = new ArrayList<>();

    private final List<Vec3> teslaTargets = new ArrayList<>();

    private final List<UUID> eqIds = new ArrayList<>();
    private final List<Double> eqHeights = new ArrayList<>();

    private final List<UUID> auroraIds = new ArrayList<>();
    private UUID hologramId;

    private final List<UUID> headIds = new ArrayList<>();
    private final List<Vec3> headPos = new ArrayList<>();

    StageEffects(DiscoShow show, DiscoEnchantments.Levels levels) {
        this.show = show;
        this.lv = levels;
    }

    // --- Cycle de vie ---------------------------------------------------------------------

    void spawn() {
        if (lv.pyro() > 0) setupPyro();
        if (lv.tesla() > 0) scanTesla();
        if (lv.equalizer() > 0) spawnEqualizer();
        if (lv.aurora() > 0) spawnAurora();
        if (lv.hologram() > 0) spawnHologram();
        if (lv.movingHeads() > 0) spawnHeads();
    }

    void tick(boolean beat) {
        int age = show.age();
        if (age < 4) return;
        if (lv.pyro() > 0) pyro(beat);
        if (lv.shockwave() > 0) shockwave(beat);
        if (lv.tesla() > 0) tesla(beat);
        if (lv.equalizer() > 0) equalizer(beat);
        if (lv.aurora() > 0) aurora();
        if (lv.lightRain() > 0) lightRain();
        if (lv.hologram() > 0) hologram();
        if (lv.fireflies() > 0) fireflies();
        if (lv.movingHeads() > 0) heads(beat);
    }

    private Vec3 jukebox() {
        return Vec3.atCenterOf(show.jukeboxPos());
    }

    private double floorY() {
        return show.jukeboxPos().getY();
    }

    /** Hauteur sous le plafond (ou au-dessus de la boule s'il n'y a pas de plafond). */
    private double topY() {
        return show.ceilingY() != Integer.MIN_VALUE ? show.ceilingY() - 0.3 : show.center().y + 2.0;
    }

    // --- Pyrotechnie ----------------------------------------------------------------------

    private void setupPyro() {
        int jets = lv.pyro() >= 2 ? 6 : 4;
        Vec3 j = jukebox();
        for (int k = 0; k < jets; k++) {
            double a = k * 2 * Math.PI / jets + Math.PI / jets;
            pyroJets.add(new Vec3(j.x + Math.cos(a) * PYRO_RING, floorY() + 0.1, j.z + Math.sin(a) * PYRO_RING));
        }
    }

    /** Colonnes de flammes sur les temps forts (simples particules : pas de dégâts, pas d'incendie). */
    private void pyro(boolean beat) {
        int every = lv.pyro() >= 2 ? 2 : 4;
        ServerLevel level = show.level();
        if (beat && show.beatCount() % every == 0) {
            pyroLeft = PYRO_JET_TICKS;
            level.playSound(null, show.jukeboxPos(), SoundEvents.BLAZE_SHOOT, SoundSource.RECORDS, 0.5f, 0.8f);
        }
        if (pyroLeft <= 0) return;
        pyroLeft--;

        RandomSource rnd = show.random();
        boolean soul = lv.pyro() >= 2;
        double up = soul ? 0.55 : 0.4;
        for (Vec3 p : pyroJets) {
            if (!level.getBlockState(BlockPos.containing(p)).isAir()) continue;
            for (int n = 0; n < 5; n++) {
                level.sendParticles(soul ? ParticleTypes.SOUL_FIRE_FLAME : ParticleTypes.FLAME,
                        p.x + (rnd.nextDouble() - 0.5) * 0.25, p.y, p.z + (rnd.nextDouble() - 0.5) * 0.25, 0,
                        (rnd.nextDouble() - 0.5) * 0.04, up * (0.7 + rnd.nextDouble() * 0.5), (rnd.nextDouble() - 0.5) * 0.04, 1.0);
            }
            if (pyroLeft == PYRO_JET_TICKS - 1) {
                level.sendParticles(ParticleTypes.LAVA, p.x, p.y + 0.2, p.z, 3, 0.1, 0.1, 0.1, 0);
            }
        }
    }

    // --- Onde de choc ---------------------------------------------------------------------

    private void shockwave(boolean beat) {
        int every = lv.shockwave() >= 2 ? 2 : 4;
        if (beat && show.beatCount() % every == 0) {
            Wave w = new Wave();
            w.start = show.age();
            waves.add(w);
        }
        ServerLevel level = show.level();
        Vec3 j = jukebox();
        double y = floorY() + 0.1;
        waves.removeIf(w -> show.age() - w.start > SHOCK_TICKS);
        for (Wave w : waves) {
            double t = (show.age() - w.start) / (double) SHOCK_TICKS;
            double r = 0.8 + t * (SHOCK_MAX_RADIUS - 0.8);
            int points = (int) Math.max(12, r * 2 * Math.PI * 2.2);
            float scale = (float) (1.8 - t);
            for (int k = 0; k < points; k++) {
                double a = k * 2 * Math.PI / points;
                level.sendParticles(new DustParticleOptions(SHOCK_COLOR, Math.max(0.4f, scale)),
                        j.x + Math.cos(a) * r, y, j.z + Math.sin(a) * r, 1, 0, 0, 0, 0);
            }
            if (lv.shockwave() >= 2) {
                // les joueurs au sol touchés par l'onde font un petit saut
                for (ServerPlayer p : level.players()) {
                    if (p.isSpectator() || !p.onGround() || w.pushed.contains(p.getUUID())) continue;
                    double d = Math.hypot(p.getX() - j.x, p.getZ() - j.z);
                    if (Math.abs(d - r) < 0.7 && Math.abs(p.getY() - floorY()) < 1.5) {
                        p.push(0, 0.35, 0);
                        // le serveur ne bouge pas le joueur lui-même : on lui envoie son nouvel élan
                        p.connection.send(new ClientboundSetEntityMotionPacket(p));
                        w.pushed.add(p.getUUID());
                    }
                }
            }
        }
    }

    // --- Arcs électriques -----------------------------------------------------------------

    /** Repère les blocs de cuivre et de fer autour du jukebox. */
    private void scanTesla() {
        teslaTargets.clear();
        ServerLevel level = show.level();
        BlockPos jb = show.jukeboxPos();
        for (BlockPos p : BlockPos.betweenClosed(jb.offset(-TESLA_RANGE, -2, -TESLA_RANGE), jb.offset(TESLA_RANGE, 6, TESLA_RANGE))) {
            BlockState st = level.getBlockState(p);
            if (st.isAir()) continue;
            String name = BuiltInRegistries.BLOCK.getKey(st.getBlock()).getPath();
            if (name.contains("copper") || name.startsWith("iron_") || name.equals("lightning_rod")) {
                teslaTargets.add(Vec3.atCenterOf(p));
                if (teslaTargets.size() > 64) return;
            }
        }
    }

    private void tesla(boolean beat) {
        if (show.age() % 100 == 0) scanTesla();
        if (!beat) return;
        RandomSource rnd = show.random();
        Vec3 from = jukebox().add(0, 0.6, 0);
        int arcs = lv.tesla() >= 2 ? 3 : 1;
        for (int n = 0; n < arcs; n++) {
            Vec3 to;
            if (!teslaTargets.isEmpty()) {
                to = teslaTargets.get(rnd.nextInt(teslaTargets.size()));
            } else {
                // pas de cuivre ni de fer : petits arcs vers le haut
                to = from.add((rnd.nextDouble() - 0.5) * 3, 1.5 + rnd.nextDouble() * 1.5, (rnd.nextDouble() - 0.5) * 3);
            }
            drawArc(from, to, rnd);
        }
        if (show.beatCount() % 4 == 0) {
            show.level().playSound(null, show.jukeboxPos(), SoundEvents.BEACON_ACTIVATE, SoundSource.RECORDS, 0.25f, 2.0f);
        }
    }

    /** Un éclair en zigzag fait d'étincelles. */
    private void drawArc(Vec3 a, Vec3 b, RandomSource rnd) {
        ServerLevel level = show.level();
        int segments = 6;
        Vec3 prev = a;
        for (int s = 1; s <= segments; s++) {
            Vec3 next = a.add(b.subtract(a).scale(s / (double) segments));
            if (s < segments) next = next.add((rnd.nextDouble() - 0.5) * 0.6, (rnd.nextDouble() - 0.5) * 0.6, (rnd.nextDouble() - 0.5) * 0.6);
            double len = next.distanceTo(prev);
            int steps = (int) Math.max(2, len * 6);
            for (int k = 0; k < steps; k++) {
                Vec3 p = prev.add(next.subtract(prev).scale(k / (double) steps));
                level.sendParticles(ParticleTypes.ELECTRIC_SPARK, p.x, p.y, p.z, 1, 0, 0, 0, 0);
            }
            prev = next;
        }
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, b.x, b.y, b.z, 8, 0.2, 0.2, 0.2, 0.15);
    }

    // --- Égaliseur ------------------------------------------------------------------------

    private void spawnEqualizer() {
        int bars = lv.equalizer() >= 2 ? EQ_BARS_2 : EQ_BARS_1;
        double ring = lv.equalizer() >= 2 ? EQ_RING_2 : EQ_RING_1;
        Vec3 j = jukebox();
        for (int k = 0; k < bars; k++) {
            double a = k * 2 * Math.PI / bars;
            Vec3 base = new Vec3(j.x + Math.cos(a) * ring, floorY() + 0.02, j.z + Math.sin(a) * ring);
            eqIds.add(show.summonItemDisplay(base, "laser", show.paletteColor(k / (float) bars, 1.0f),
                    DiscoExtras.laserTransform(new Vec3(0, 1, 0), 0, 0.05, EQ_WIDTH)));
            eqHeights.add(0.05);
        }
    }

    /** Les barres bondissent sur chaque temps puis retombent doucement, comme un égaliseur. */
    private void equalizer(boolean beat) {
        RandomSource rnd = show.random();
        double max = lv.equalizer() >= 2 ? EQ_MAX_2 : EQ_MAX_1;
        for (int k = 0; k < eqIds.size(); k++) {
            double h = eqHeights.get(k);
            if (beat) h = Math.max(h, max * (0.35 + rnd.nextDouble() * 0.65));
            else h = Math.max(0.05, h * 0.9);
            eqHeights.set(k, h);
            if (show.age() % 2 == 0) {
                int color = show.paletteColor(show.age() * 0.005f + k / (float) eqIds.size(), 1.0f);
                show.merge(eqIds.get(k), DiscoShow.itemNbt("laser", color) + ","
                        + DiscoShow.interpolated(DiscoExtras.laserTransform(new Vec3(0, 1, 0), 0, h, EQ_WIDTH), 2));
            }
        }
    }

    // --- Aurore ---------------------------------------------------------------------------

    private void spawnAurora() {
        Vec3 j = jukebox();
        double y = topY() - AURORA_HEIGHT / 2 - 0.2;
        for (int i = 0; i < AURORA_CURTAINS; i++) {
            Vec3 pos = new Vec3(j.x + (i - 1) * 2.5, y - i * 0.4, j.z + (i - 1) * 1.5);
            auroraIds.add(show.summonItemDisplay(pos, "aurora", auroraColor(i), auroraTransform(0f, auroraYaw(i, 0))));
        }
    }

    /** Orientation d'un rideau (degrés) : il ondule lentement autour de sa direction de base. */
    private static double auroraYaw(int i, int age) {
        return i * 60 + 20 * Math.sin(age * 0.008 + i);
    }

    /**
     * Rideau vertical : la nappe plate est tournée de 90° autour de sa longueur (roulis), puis
     * orientée horizontalement (yaw). Tout passe par la transformation, envoyée avec une précision
     * complète : la rotation de l'entité, elle, n'est envoyée que par pas de 1,4° et donnait des
     * à-coups sur un mouvement aussi lent.
     */
    private static String auroraTransform(float scale, double yawDeg) {
        double h = Math.toRadians(yawDeg) / 2;
        double sy = Math.sin(h), cy = Math.cos(h);
        double r = Math.sqrt(0.5);                    // sin et cos de 45° (demi-angle de 90°)
        // produit (rotation autour de Y) x (rotation de 90° autour de Z)
        double qx = sy * r, qy = sy * r, qz = cy * r, qw = cy * r;
        return String.format(Locale.ROOT,
                "transformation:{left_rotation:[%.5ff,%.5ff,%.5ff,%.5ff],right_rotation:[0f,0f,0f,1f],"
                        + "translation:[0f,0f,0f],scale:[%.4ff,1f,%.4ff]}",
                qx, qy, qz, qw, AURORA_HEIGHT * scale, AURORA_LENGTH * scale);
    }

    private int auroraColor(int i) {
        // verts, cyans et violets qui glissent doucement
        float t = (float) (0.5 + 0.5 * Math.sin(show.age() * 0.01 + i * 1.7));
        return DiscoShow.hsv(0.33f + t * 0.45f, 0.75f, 1.0f);
    }

    private void aurora() {
        int age = show.age();
        for (int i = 0; i < auroraIds.size(); i++) {
            UUID id = auroraIds.get(i);
            Entity e = show.entity(id);
            if (e == null) continue;
            if (age == 5) {
                // apparition : le rideau se déploie en 3 secondes
                show.merge(id, DiscoShow.interpolated(auroraTransform(1f, auroraYaw(i, age + 60)), 60));
            } else if (age > 65 && age % 2 == 0) {
                // ondulation : mise à jour tous les 2 ticks, animée en douceur par le jeu
                String data = DiscoShow.interpolated(auroraTransform(1f, auroraYaw(i, age + 2)), 2);
                if (age % 10 == i * 2) data = DiscoShow.itemNbt("aurora", auroraColor(i)) + "," + data;
                show.merge(id, data);
            }
        }
    }

    // --- Pluie de lumière -----------------------------------------------------------------

    private void lightRain() {
        ServerLevel level = show.level();
        RandomSource rnd = show.random();
        Vec3 j = jukebox();
        double top = topY();
        for (int n = 0; n < 3; n++) {
            double a = rnd.nextDouble() * Math.PI * 2;
            double d = Math.sqrt(rnd.nextDouble()) * RAIN_RADIUS;
            level.sendParticles(ParticleTypes.FALLING_OBSIDIAN_TEAR, j.x + Math.cos(a) * d, top, j.z + Math.sin(a) * d,
                    1, 0, 0, 0, 0);
        }
    }

    // --- Disque géant ---------------------------------------------------------------------

    private void spawnHologram() {
        BlockEntity be = show.level().getBlockEntity(show.jukeboxPos());
        if (!(be instanceof JukeboxBlockEntity jukebox)) return;
        ItemStack disc = jukebox.getTheItem();
        if (disc.isEmpty()) return;
        String itemId = BuiltInRegistries.ITEM.getKey(disc.getItem()).toString();
        Vec3 pos = jukebox().add(0, 1.6, 0);
        UUID id = show.newId();
        show.run(String.format(Locale.ROOT,
                "summon minecraft:item_display %.3f %.3f %.3f {UUID:%s,%s,item:{id:\"%s\",count:1},"
                        + "item_display:\"fixed\",brightness:{sky:15,block:15},view_range:3.0f,teleport_duration:3,%s}",
                pos.x, pos.y, pos.z, DiscoShow.uuidNbt(id), show.sessionAndShowTags(), itemId,
                DiscoShow.transform(0, 0, 0, 0, 0, 0)));
        hologramId = id;
    }

    private void hologram() {
        if (hologramId == null) return;
        Entity e = show.entity(hologramId);
        if (e == null) return;
        int age = show.age();
        if (age == 5) show.merge(hologramId, DiscoShow.interpolated(DiscoShow.transform(0, 0, 0, 1.6f, 1.6f, 1.6f), 20));
        Vec3 base = jukebox().add(0, 1.6, 0);
        e.setPos(base.x, base.y + Math.sin(age * 0.08) * 0.12, base.z);   // flotte doucement
        e.setYRot(Mth.wrapDegrees(age * 3.0f));                           // tourne sur lui-même
    }

    // --- Lucioles -------------------------------------------------------------------------

    private void fireflies() {
        if (show.age() % 2 != 0) return;
        ServerLevel level = show.level();
        RandomSource rnd = show.random();
        Vec3 j = jukebox();
        double a = rnd.nextDouble() * Math.PI * 2;
        double d = Math.sqrt(rnd.nextDouble()) * FIREFLY_RADIUS;
        level.sendParticles(ParticleTypes.FIREFLY, j.x + Math.cos(a) * d, floorY() + 0.5 + rnd.nextDouble() * 2.5,
                j.z + Math.sin(a) * d, 1, 0, 0, 0, 0);
    }

    // --- Projecteurs rotatifs -------------------------------------------------------------

    private void spawnHeads() {
        int n = lv.movingHeads() >= 2 ? 8 : 4;
        Vec3 j = jukebox();
        double y = topY();
        for (int k = 0; k < n; k++) {
            double a = k * 2 * Math.PI / n + Math.PI / 4;
            Vec3 p = new Vec3(j.x + Math.cos(a) * HEADS_RADIUS, y, j.z + Math.sin(a) * HEADS_RADIUS);
            headPos.add(p);
            headIds.add(show.summonItemDisplay(p, "laser", show.paletteColor(k / (float) n, 1.0f),
                    DiscoExtras.laserTransform(new Vec3(0, -1, 0), 0, 0.05, HEADS_WIDTH)));
        }
    }

    /**
     * Des faisceaux accrochés en hauteur autour de la piste, qui balaient le sol en rythme :
     * ils visent la piste et décrivent des huit, chacun décalé par rapport à son voisin.
     */
    private void heads(boolean beat) {
        int n = headIds.size();
        double speed = lv.movingHeads() >= 2 ? 1.6 : 1.0;
        double t = show.beatTime() * speed;
        Vec3 j = jukebox();
        for (int k = 0; k < n; k++) {
            Vec3 p = headPos.get(k);
            // cible au sol qui décrit un huit autour du jukebox
            double ph = t * Math.PI / 4 + k * Math.PI / 2;
            Vec3 target = new Vec3(j.x + Math.sin(ph) * 3.5, floorY(), j.z + Math.sin(ph * 2) * 2.0);
            Vec3 dir = target.subtract(p).normalize();
            double len = reach(p, dir);
            float width = beat ? HEADS_WIDTH * 1.4f : HEADS_WIDTH;
            String data = DiscoShow.interpolated(DiscoExtras.laserTransform(dir, 0, len, width), 2);
            if (show.age() % 10 == k % 10) {
                data = DiscoShow.itemNbt("laser", show.paletteColor(show.age() * 0.004f + k / (float) n, 1.0f)) + "," + data;
            }
            show.merge(headIds.get(k), data);
        }
    }

    private double reach(Vec3 from, Vec3 dir) {
        Vec3 to = from.add(dir.scale(HEADS_RANGE));
        BlockHitResult hit = show.level().clip(new ClipContext(from.add(dir.scale(0.3)), to,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
        return hit.getType() == HitResult.Type.BLOCK ? hit.getLocation().distanceTo(from) : HEADS_RANGE;
    }
}
