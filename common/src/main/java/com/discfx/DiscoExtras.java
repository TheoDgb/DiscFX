package com.discfx;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.BeaconBeamBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Les effets des autres enchantements (tout sauf Boule disco et Pénombre, gérés par DiscoShow).
 * Chaque effet ne fait rien si son enchantement est absent du disque.
 */
final class DiscoExtras {

    // --- Réglages ------------------------------------------------------------------------

    /** Stroboscope : mettre false pour le couper complètement (photosensibilité). */
    static final boolean STROBE_ENABLED = true;

    private static final double SPOT_RANGE = 16.0;          // portée des projecteurs
    private static final int SPOT_MAX = 6;                   // projecteurs max (niveau II)
    private static final int SPOT_COLOR = 0xFFF0D0;          // blanc chaud
    private static final float SPOT_WIDTH = 2.0f;
    /** Cercle de particules aux pieds des joueurs éclairés : désactivé par défaut (/discfx spotlight particles on). */
    private static volatile boolean spotParticles = false;

    static void setSpotParticles(boolean enabled) {
        spotParticles = enabled;
    }

    private static final int SPOT_SWITCH_TICKS = 200;        // niveau I : change de cible toutes les 10 s
    private static final int SPOT_LIGHT_LEVEL = 10;          // petite vraie lumière aux pieds du joueur
    private static final float SPOT_POOL_SIZE = 1.8f;        // diamètre du rond de lumière au sol (blocs)
    private static final int SPOT_MAX_SEGMENTS = 4;          // changements de couleur max (vitres traversées)

    private static final int LASER_COLOR = 0x20FF40;         // vert laser
    private static final float LASER_WIDTH = 0.4f;           // ~5 cm de halo
    private static final double LASER_RANGE = 24.0;
    private static final float LASER_LEAN = 35f;             // inclinaison gauche / droite max (degrés)
    private static final float LASER_FAN = 35f;              // éventail : inclinaison des lasers des coins (degrés)
    private static final int LASER_MAX_SEGMENTS = 3;         // changements de couleur max (vitres traversées)

    private static final double SMOKE_RING = 2.5;            // rayon du cercle des jets de fumée
    private static final int SMOKE_JET_TICKS = 8;

    private static final double CONFETTI_RADIUS = 5.0;

    private static final double MIST_RADIUS_1 = 8.0;        // rayon max de la brume, niveau I (blocs)
    private static final double MIST_RADIUS_2 = 12.0;       // rayon max de la brume, niveau II
    private static final double GROOVE_RANGE = 10.0;
    private static final double EUPHORIA_RANGE = 12.0;

    // --- État -----------------------------------------------------------------------------

    private final DiscoShow show;
    private final DiscoEnchantments.Levels lv;

    /** joueur -> morceaux de faisceau (un morceau par couleur, quand il traverse des vitres) */
    private final Map<UUID, List<UUID>> spotSegments = new HashMap<>();
    /** joueur -> bloc de lumière posé à ses pieds */
    private final Map<UUID, BlockPos> spotLights = new HashMap<>();
    /** joueur -> rond de lumière au sol */
    private final Map<UUID, UUID> spotPools = new HashMap<>();
    private UUID soloTarget;
    private int soloUntil;

    private final List<UUID> tileIds = new ArrayList<>();
    private final List<int[]> tileOffsets = new ArrayList<>();

    /** Pour chaque laser : ses morceaux (un par couleur quand il traverse des vitres teintées). */
    private final List<List<UUID>> laserSegs = new ArrayList<>();
    /** Dernière couleur envoyée / morceau caché, pour ne renvoyer que ce qui change. */
    private final Map<UUID, Integer> laserSegColor = new HashMap<>();
    private final Map<UUID, Boolean> laserSegHidden = new HashMap<>();

    private int smokeLeft;

    /** Couches de brume (2 au niveau I, 3 au niveau II), centrées sur le jukebox. */
    private final List<UUID> mistLayers = new ArrayList<>();
    private double mistSize;

    DiscoExtras(DiscoShow show, DiscoEnchantments.Levels levels) {
        this.show = show;
        this.lv = levels;
    }

    private record Segment(Vec3 from, Vec3 to, int color) {}

    // --- Cycle de vie ---------------------------------------------------------------------

    void spawn() {
        if (lv.danceFloor() > 0) spawnDanceFloor();
        if (lv.laser() > 0) spawnLasers();
        if (lv.mist() > 0) spawnMist();
    }

    void tick(boolean beat) {
        int age = show.age();

        if (age == 2) {
            for (UUID id : tileIds) show.merge(id, DiscoShow.interpolated(tileTransform(), 20));
            for (int i = 0; i < mistLayers.size(); i++) {
                // la brume se répand doucement ; les couches du haut sont un peu plus petites
                float s = (float) (mistSize * (1.0 - i * 0.12));
                show.merge(mistLayers.get(i), DiscoShow.interpolated(DiscoShow.transform(0, 0, 0, s, 1, s), 50));
            }
        }
        if (age < 4) return;

        if (lv.strobe() > 0 && STROBE_ENABLED && beat && (lv.strobe() >= 2 || show.beatCount() % 4 == 0)) strobe();
        if (lv.spotlight() > 0) spotlights();
        if (lv.danceFloor() > 0 && beat) recolorTiles();
        if (lv.laser() > 0) lasers(beat);
        if (lv.smoke() > 0) smoke(beat);
        if (lv.confetti() > 0) confetti();
        if (lv.groove() > 0) groove(beat);
        if (lv.euphoria() > 0) euphoria(beat);
        if (lv.mist() > 0) mist();
    }

    /** Fin du spectacle : on retire les lumières posées aux pieds des joueurs. */
    void cleanup(boolean touchWorld) {
        if (touchWorld) {
            for (BlockPos pos : spotLights.values()) removeLight(pos);
        }
        spotLights.clear();
    }

    // --- Stroboscope ----------------------------------------------------------------------

    private void strobe() {
        Vec3 j = Vec3.atCenterOf(show.jukeboxPos());
        Vec3 c = show.center();
        List<Vec3> points = new ArrayList<>();
        points.add(c);
        for (int k = 0; k < 4; k++) {
            double a = k * Math.PI / 2 + Math.PI / 4;
            points.add(new Vec3(j.x + Math.cos(a) * 3, c.y - 1, j.z + Math.sin(a) * 3));
        }
        for (Vec3 p : points) {
            // Le flash de feu d'artifice (le plus gros flash blanc du jeu). Selon la version, la
            // particule "flash" prend une couleur ou non : on envoie les deux syntaxes, celle qui
            // n'est pas valide est simplement ignorée.
            show.run(String.format(Locale.ROOT, "particle minecraft:flash{color:-1} %.2f %.2f %.2f 0 0 0 0 1 force", p.x, p.y, p.z));
            show.run(String.format(Locale.ROOT, "particle minecraft:flash %.2f %.2f %.2f 0 0 0 0 1 force", p.x, p.y, p.z));
        }
    }

    // --- Projecteurs ----------------------------------------------------------------------

    private void spotlights() {
        ServerLevel level = show.level();
        Vec3 j = Vec3.atCenterOf(show.jukeboxPos());
        List<ServerPlayer> inRange = new ArrayList<>();
        for (ServerPlayer p : level.players()) {
            if (!p.isSpectator() && p.position().distanceTo(j) <= SPOT_RANGE) inRange.add(p);
        }

        // Qui éclairer ?
        List<UUID> wanted = new ArrayList<>();
        if (lv.spotlight() >= 2) {
            for (int i = 0; i < inRange.size() && i < SPOT_MAX; i++) wanted.add(inRange.get(i).getUUID());
        } else if (!inRange.isEmpty()) {
            boolean stillThere = false;
            for (ServerPlayer p : inRange) if (p.getUUID().equals(soloTarget)) stillThere = true;
            if (!stillThere || show.age() >= soloUntil) {
                soloTarget = inRange.get(show.random().nextInt(inRange.size())).getUUID();
                soloUntil = show.age() + SPOT_SWITCH_TICKS;
            }
            wanted.add(soloTarget);
        }

        // Projecteurs en trop : on les éteint
        Iterator<Map.Entry<UUID, List<UUID>>> it = spotSegments.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, List<UUID>> e = it.next();
            if (!wanted.contains(e.getKey())) {
                for (UUID id : e.getValue()) show.discard(id);
                BlockPos light = spotLights.remove(e.getKey());
                if (light != null) removeLight(light);
                UUID pool = spotPools.remove(e.getKey());
                if (pool != null) show.discard(pool);
                it.remove();
            }
        }

        Vec3 origin = show.center();
        for (ServerPlayer p : inRange) {
            if (!wanted.contains(p.getUUID())) continue;
            // Le faisceau vise les pieds du joueur
            Vec3 target = p.position().add(0, 0.05, 0);
            if (target.distanceTo(origin) < 0.5) continue;
            List<Segment> segments = traceSpot(level, origin, target);
            updateSegments(p.getUUID(), segments);
            moveFootLight(level, p);
            updatePool(p, segments.get(segments.size() - 1).color());
            // cercle de particules aux pieds, de la couleur du faisceau qui arrive sur le joueur
            if (spotParticles && show.age() % 2 == 0) {
                int color = segments.get(segments.size() - 1).color();
                for (int k = 0; k < 6; k++) {
                    double a = k * Math.PI / 3 + show.age() * 0.1;
                    level.sendParticles(new DustParticleOptions(color, 1.2f),
                            p.getX() + Math.cos(a) * 0.7, p.getY() + 0.1, p.getZ() + Math.sin(a) * 0.7, 1, 0, 0, 0, 0);
                }
            }
        }
    }

    /**
     * Découpe le faisceau en morceaux : à chaque vitre teintée traversée, la lumière prend la
     * couleur de la vitre pour la suite du trajet.
     */
    private List<Segment> traceSpot(ServerLevel level, Vec3 origin, Vec3 target) {
        List<Segment> segments = new ArrayList<>();
        Vec3 d = target.subtract(origin);
        double len = d.length();
        Vec3 dir = d.scale(1.0 / len);
        int color = SPOT_COLOR;
        Vec3 start = origin;
        BlockPos last = null;
        for (double t = 0; t <= len; t += 0.2) {
            Vec3 p = origin.add(dir.scale(t));
            BlockPos bp = BlockPos.containing(p);
            if (bp.equals(last)) continue;
            last = bp;
            BlockState st = level.getBlockState(bp);
            if (st.getBlock() instanceof BeaconBeamBlock glass) {
                int c = glass.getColor().getTextureDiffuseColor() & 0xFFFFFF;
                if (c != color && segments.size() < SPOT_MAX_SEGMENTS - 1) {
                    if (p.distanceTo(start) > 0.05) segments.add(new Segment(start, p, color));
                    start = p;
                    color = c;
                }
            }
        }
        segments.add(new Segment(start, target, color));
        return segments;
    }

    private void updateSegments(UUID player, List<Segment> segments) {
        List<UUID> ids = spotSegments.computeIfAbsent(player, k -> new ArrayList<>());
        // autant d'entités que de morceaux
        while (ids.size() > segments.size()) show.discard(ids.remove(ids.size() - 1));

        for (int i = 0; i < segments.size(); i++) {
            Segment s = segments.get(i);
            Vec3 d = s.to().subtract(s.from());
            double len = d.length();
            Vec3 mid = s.from().add(d.scale(0.5));
            float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z));
            float pitch = (float) -Math.toDegrees(Math.asin(Mth.clamp(d.y / Math.max(len, 1e-6), -1, 1)));
            String tr = DiscoShow.transform(0, 0, 0, SPOT_WIDTH, SPOT_WIDTH, (float) len);

            Entity beam = i < ids.size() ? show.entity(ids.get(i)) : null;
            if (beam == null) {
                UUID id = show.summonItemDisplay(mid, "spot", s.color(), tr);
                if (i < ids.size()) ids.set(i, id); else ids.add(id);
                beam = show.entity(id);
            } else if (show.age() % 2 == 0) {
                show.merge(ids.get(i), DiscoShow.itemNbt("spot", s.color()) + "," + DiscoShow.interpolated(tr, 2));
            }
            if (beam != null) {
                beam.setPos(mid.x, mid.y, mid.z);
                beam.setYRot(Mth.wrapDegrees(yaw));
                beam.setXRot(pitch);
            }
        }
    }

    /**
     * Le rond de lumière au sol : très lumineux, bord net, de la couleur du faisceau.
     * (La lumière vanilla baisse toujours d'un niveau par bloc ; ce rond donne l'effet
     * « projecteur de scène » sans éclairer toute la pièce.)
     */
    private void updatePool(ServerPlayer p, int color) {
        Vec3 pos = new Vec3(p.getX(), p.getY() + 0.03, p.getZ());
        UUID id = spotPools.get(p.getUUID());
        Entity pool = id == null ? null : show.entity(id);
        if (pool == null) {
            id = show.summonItemDisplay(pos, "spot_pool", color,
                    DiscoShow.transform(0, 0, 0, SPOT_POOL_SIZE, 1, SPOT_POOL_SIZE));
            spotPools.put(p.getUUID(), id);
            return;
        }
        pool.setPos(pos.x, pos.y, pos.z);
        if (show.age() % 4 == 0) show.merge(id, DiscoShow.itemNbt("spot_pool", color));
    }

    /** Une petite vraie lumière qui suit le joueur. */
    private void moveFootLight(ServerLevel level, ServerPlayer p) {
        BlockPos feet = p.blockPosition();
        BlockPos old = spotLights.get(p.getUUID());
        if (feet.equals(old)) return;
        if (old != null) removeLight(old);
        if (level.getBlockState(feet).isAir()) {
            level.setBlock(feet, Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, SPOT_LIGHT_LEVEL), 3);
            spotLights.put(p.getUUID(), feet);
        } else {
            spotLights.remove(p.getUUID());
        }
    }

    private void removeLight(BlockPos pos) {
        ServerLevel level = show.level();
        if (level.isLoaded(pos) && level.getBlockState(pos).is(Blocks.LIGHT)
                && !pos.equals(show.ballCell())) {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        }
    }

    // --- Piste de danse -------------------------------------------------------------------

    private void spawnDanceFloor() {
        ServerLevel level = show.level();
        BlockPos jb = show.jukeboxPos();
        int r = lv.danceFloor() >= 2 ? 4 : 2;
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                if (dx == 0 && dz == 0) continue;
                BlockPos p = jb.offset(dx, 0, dz);
                BlockState here = level.getBlockState(p);
                if (!here.isAir() && !here.is(Blocks.LIGHT)) continue;     // il faut de la place
                if (level.getBlockState(p.below()).isAir()) continue;      // et un sol
                Vec3 pos = new Vec3(p.getX() + 0.5, p.getY() + 0.02, p.getZ() + 0.5);
                tileIds.add(show.summonItemDisplay(pos, "tile", 0xFFFFFF, DiscoShow.transform(0, 0, 0, 0, 1, 0)));
                tileOffsets.add(new int[]{dx, dz});
            }
        }
    }

    private static String tileTransform() {
        return DiscoShow.transform(0, 0, 0, 0.94f, 1, 0.94f);
    }

    private void recolorTiles() {
        int beat = show.beatCount();
        RandomSource rnd = show.random();
        for (int i = 0; i < tileIds.size(); i++) {
            int[] o = tileOffsets.get(i);
            int color;
            if (lv.danceFloor() >= 2) {
                color = show.paletteColor(rnd.nextFloat(), 1.0f);                       // chaque dalle au hasard
            } else {
                color = show.paletteColor(beat * 0.11f + (((o[0] + o[1]) & 1) * 0.5f), 1.0f); // damier
            }
            show.merge(tileIds.get(i), DiscoShow.itemNbt("tile", color));
        }
    }

    // --- Lasers ---------------------------------------------------------------------------

    /** Un émetteur fixe sur un bord inférieur du jukebox, tourné vers l'extérieur. */
    private record Emitter(Vec3 pos, float outwardYaw) {}

    private Emitter[] emitters = new Emitter[0];

    /**
     * Lasers verts fixés tout le long des 4 bords inférieurs du jukebox : 9 par côté, coins
     * compris (36 lasers, deux par coin). Chacun pivote autour de son point de départ,
     * qui ne bouge jamais, dans le plan vertical face à son bord (de l'horizontale, au ras du sol, jusqu'au ciel).
     *
     * Chorégraphie en boucle, calée sur les temps de la musique (deux fois plus rapide au niveau II) :
     *  - tous ensemble, de l'horizontale jusqu'au ciel puis retour ;
     *  - vague : ils montent et redescendent un par un en faisant le tour du jukebox ;
     *  - ils se lèvent, penchent à gauche et à droite ensemble, puis redescendent.
     */
    private void spawnLasers() {
        BlockPos jb = show.jukeboxPos();
        double x0 = jb.getX(), z0 = jb.getZ(), y = jb.getY() + 0.05, o = 0.03;
        List<Emitter> list = new ArrayList<>();
        // Tour du jukebox : nord, est, sud, ouest. 9 lasers par côté, coins compris : chaque coin
        // a donc deux lasers, un pour chacun des deux côtés. Chaque côté s'ouvre en éventail.
        for (int k = 0; k <= 8; k++) {
            double t = k / 8.0;
            list.add(new Emitter(new Vec3(x0 + t, y, z0 - o), 180f + fan(t)));          // nord
        }
        for (int k = 0; k <= 8; k++) {
            double t = k / 8.0;
            list.add(new Emitter(new Vec3(x0 + 1 + o, y, z0 + t), -90f + fan(t)));      // est
        }
        for (int k = 0; k <= 8; k++) {
            double t = k / 8.0;
            list.add(new Emitter(new Vec3(x0 + 1 - t, y, z0 + 1 + o), 0f + fan(t)));    // sud
        }
        for (int k = 0; k <= 8; k++) {
            double t = k / 8.0;
            list.add(new Emitter(new Vec3(x0 - o, y, z0 + 1 - t), 90f + fan(t)));       // ouest
        }
        emitters = list.toArray(new Emitter[0]);

        for (Emitter em : emitters) {
            // L'entité est posée sur l'émetteur et n'en bouge plus jamais
            UUID id = show.summonItemDisplay(em.pos(), "laser", LASER_COLOR,
                    laserTransform(new Vec3(0, 0, -1), 0, 0.02, LASER_WIDTH));
            laserSegColor.put(id, LASER_COLOR);
            List<UUID> segs = new ArrayList<>();
            segs.add(id);
            laserSegs.add(segs);
        }
    }

    /**
     * Éventail : au milieu d'un côté le laser est perpendiculaire au bord ; vers les coins il
     * s'incline vers le coin (jusqu'à LASER_FAN degrés), pour remplir les diagonales.
     */
    private static float fan(double t) {
        return (float) ((t - 0.5) * 2 * LASER_FAN);
    }

    /** 0 -> 1 -> 0 en douceur (u entre 0 et 1). */
    private static double bump(double u) {
        u = Mth.clamp(u, 0, 1);
        return Math.sin(Math.PI * u);
    }

    /**
     * Transformation d'un laser : rotation qui amène l'axe +Y du modèle sur la direction voulue,
     * puis étirement de la longueur. {@code start} décale le début du morceau le long du laser
     * (pour les morceaux après une vitre) : toutes les entités restent posées sur l'émetteur.
     */
    static String laserTransform(Vec3 dir, double start, double length, float width) {
        // quaternion de +Y vers dir : (Y x dir, 1 + Y.dir), normalisé
        double qx = dir.z, qy = 0, qz = -dir.x, qw = 1 + dir.y;
        if (qw < 1e-4) { qx = 1; qy = 0; qz = 0; qw = 0; }    // vers le bas : demi-tour autour de X
        double n = Math.sqrt(qx * qx + qy * qy + qz * qz + qw * qw);
        return String.format(Locale.ROOT,
                "transformation:{left_rotation:[%.5ff,%.5ff,%.5ff,%.5ff],right_rotation:[0f,0f,0f,1f],"
                        + "translation:[%.4ff,%.4ff,%.4ff],scale:[%.4ff,%.4ff,%.4ff]}",
                qx / n, qy / n, qz / n, qw / n,
                (float) (dir.x * start), (float) (dir.y * start), (float) (dir.z * start),
                width, length, width);
    }

    private void lasers(boolean beat) {
        int n = laserSegs.size();
        double speed = lv.laser() >= 2 ? 2.0 : 1.0;
        double bt = show.beatTime() * speed;
        double cycle = bt < 0 ? -1 : bt % 24.0;   // avant le premier temps : lasers à l'horizontale

        for (int i = 0; i < n; i++) {
            Emitter em = emitters[i];

            // "raise" : 0 = à l'horizontale (frôle le sol), 1 = vise le ciel
            double raise;
            float lean = 0f;
            if (cycle < 0) {
                raise = 0;
            } else if (cycle < 8) {
                raise = bump(cycle / 8.0);                                   // tous ensemble
            } else if (cycle < 16) {
                double delay = (i / (double) n) * 4.0;                       // vague autour du jukebox
                raise = bump((cycle - 8 - delay) / 4.0);
            } else {
                double t = cycle - 16;                                        // 0..8
                double up = Mth.clamp(t < 1 ? t : (t > 7 ? 8 - t : 1), 0, 1); // se lève en 1 temps, redescend en 1 temps
                raise = 0.55 * up;                                            // à mi-hauteur, vers l'extérieur
                lean = (float) (LASER_LEAN * Math.sin(Math.PI * 2 * (t - 1) / 3.0) * up);
            }

            float pitch = (float) (-90.0 * raise);                            // 0 = horizontal, -90 = ciel
            float yaw = em.outwardYaw() + lean;
            Vec3 dir = Vec3.directionFromRotation(pitch, yaw);
            float width = beat ? LASER_WIDTH * 1.5f : LASER_WIDTH;
            updateLaserSegments(laserSegs.get(i), em.pos(), dir, traceLaser(em.pos(), dir), width);
        }
    }

    /** Un morceau de laser : de {@code start} à {@code end} blocs de l'émetteur, d'une couleur. */
    private record LaserSeg(double start, double end, int color) {}

    /**
     * Suit le laser : il traverse le verre (le verre teinté de couleur lui donne sa couleur),
     * et s'arrête sur tout autre bloc solide, y compris le verre fumé.
     */
    private List<LaserSeg> traceLaser(Vec3 origin, Vec3 dir) {
        ServerLevel level = show.level();
        List<LaserSeg> segs = new ArrayList<>();
        double start = 0, travelled = 0;
        int color = LASER_COLOR;
        for (int guard = 0; guard < 12; guard++) {
            Vec3 a = origin.add(dir.scale(travelled + 0.01));
            Vec3 b = origin.add(dir.scale(LASER_RANGE));
            BlockHitResult hit = level.clip(new ClipContext(a, b,
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
            if (hit.getType() != HitResult.Type.BLOCK) break;

            double d = hit.getLocation().distanceTo(origin);
            BlockState st = level.getBlockState(hit.getBlockPos());
            boolean stained = st.getBlock() instanceof BeaconBeamBlock;
            boolean clear = st.is(Blocks.GLASS) || st.is(Blocks.GLASS_PANE);
            if (!stained && !clear) {
                segs.add(new LaserSeg(start, Math.max(start + 0.02, d), color));
                return segs;
            }
            if (stained) {
                int c = ((BeaconBeamBlock) st.getBlock()).getColor().getTextureDiffuseColor() & 0xFFFFFF;
                if (c != color && segs.size() < LASER_MAX_SEGMENTS - 1) {
                    if (d - start > 0.02) segs.add(new LaserSeg(start, d, color));
                    start = d;
                    color = c;
                }
            }
            travelled = Math.max(d, exitDistance(origin, dir, hit.getBlockPos()));   // on ressort du bloc de verre
        }
        segs.add(new LaserSeg(start, LASER_RANGE, color));
        return segs;
    }

    /** Distance (le long du laser) à laquelle il ressort du bloc {@code pos}. */
    private static double exitDistance(Vec3 o, Vec3 d, BlockPos pos) {
        double t = Double.MAX_VALUE;
        if (d.x > 1e-9) t = Math.min(t, (pos.getX() + 1 - o.x) / d.x); else if (d.x < -1e-9) t = Math.min(t, (pos.getX() - o.x) / d.x);
        if (d.y > 1e-9) t = Math.min(t, (pos.getY() + 1 - o.y) / d.y); else if (d.y < -1e-9) t = Math.min(t, (pos.getY() - o.y) / d.y);
        if (d.z > 1e-9) t = Math.min(t, (pos.getZ() + 1 - o.z) / d.z); else if (d.z < -1e-9) t = Math.min(t, (pos.getZ() - o.z) / d.z);
        return t == Double.MAX_VALUE ? 0 : t;
    }

    /** Envoie la position de chaque morceau ; crée ou cache les morceaux selon les vitres traversées. */
    private void updateLaserSegments(List<UUID> ids, Vec3 emitter, Vec3 dir, List<LaserSeg> segs, float width) {
        for (int k = 0; k < Math.max(ids.size(), segs.size()); k++) {
            if (k < segs.size()) {
                LaserSeg s = segs.get(k);
                String tr = laserTransform(dir, s.start(), s.end() - s.start(), width);
                if (k >= ids.size()) {
                    UUID id = show.summonItemDisplay(emitter, "laser", s.color(), tr);
                    ids.add(id);
                    laserSegColor.put(id, s.color());
                    continue;
                }
                UUID id = ids.get(k);
                String data = DiscoShow.interpolated(tr, 2);
                Integer last = laserSegColor.get(id);
                if (last == null || last != s.color()) {
                    data = DiscoShow.itemNbt("laser", s.color()) + "," + data;
                    laserSegColor.put(id, s.color());
                }
                laserSegHidden.put(id, false);
                // mise à jour à chaque tick, animée sur 2 ticks : le mouvement est lissé, sans à-coups
                show.merge(id, data);
            } else {
                UUID id = ids.get(k);
                if (!Boolean.TRUE.equals(laserSegHidden.get(id))) {
                    show.merge(id, DiscoShow.transform(0, 0, 0, 0, 0, 0));   // morceau inutile : caché
                    laserSegHidden.put(id, true);
                }
            }
        }
    }

    // --- Fumigène -------------------------------------------------------------------------

    private void smoke(boolean beat) {
        int every = lv.smoke() >= 2 ? 2 : 4;
        if (beat && show.beatCount() % every == 0) smokeLeft = SMOKE_JET_TICKS;
        if (smokeLeft <= 0) return;
        smokeLeft--;

        ServerLevel level = show.level();
        RandomSource rnd = show.random();
        BlockPos jb = show.jukeboxPos();
        int jets = lv.smoke() >= 2 ? 8 : 4;
        double up = lv.smoke() >= 2 ? 0.55 : 0.35;
        for (int k = 0; k < jets; k++) {
            double a = k * 2 * Math.PI / jets;
            double x = jb.getX() + 0.5 + Math.cos(a) * SMOKE_RING;
            double z = jb.getZ() + 0.5 + Math.sin(a) * SMOKE_RING;
            double y = jb.getY() + 0.1;
            if (!level.getBlockState(BlockPos.containing(x, y, z)).isAir()) continue;
            for (int n = 0; n < 3; n++) {
                // count = 0 : les 3 valeurs suivantes sont la vitesse de la particule
                level.sendParticles(ParticleTypes.CLOUD, x + (rnd.nextDouble() - 0.5) * 0.2, y,
                        z + (rnd.nextDouble() - 0.5) * 0.2, 0,
                        (rnd.nextDouble() - 0.5) * 0.05, up * (0.8 + rnd.nextDouble() * 0.4), (rnd.nextDouble() - 0.5) * 0.05, 1.0);
            }
        }
    }

    // --- Confettis ------------------------------------------------------------------------

    private void confetti() {
        ServerLevel level = show.level();
        RandomSource rnd = show.random();
        Vec3 j = Vec3.atCenterOf(show.jukeboxPos());
        double top = show.ceilingY() != Integer.MIN_VALUE ? show.ceilingY() - 0.3 : show.center().y + 1.5;
        for (int i = 0; i < 2; i++) {
            double x = j.x + (rnd.nextDouble() * 2 - 1) * CONFETTI_RADIUS;
            double z = j.z + (rnd.nextDouble() * 2 - 1) * CONFETTI_RADIUS;
            // Feuilles teintées : elles tombent en virevoltant, comme des confettis
            level.sendParticles(ColorParticleOption.create(ParticleTypes.TINTED_LEAVES,
                    0xFF000000 | show.paletteColor(rnd.nextFloat(), 1.0f)), x, top, z, 1, 0, 0, 0, 0);
        }
    }

    // --- Brume ----------------------------------------------------------------------------

    private double mistRadius() {
        return lv.mist() >= 2 ? MIST_RADIUS_2 : MIST_RADIUS_1;
    }

    /**
     * Nappe de brume posée au sol, centrée sur le jukebox : plusieurs couches plates qui tournent
     * lentement en sens opposés. Toujours à sa taille maximale (elle peut dépasser dans les murs
     * d'une petite pièce).
     */
    private void spawnMist() {
        mistSize = mistRadius() * 2.0;
        BlockPos jb = show.jukeboxPos();
        int layers = lv.mist() >= 2 ? 3 : 2;
        for (int i = 0; i < layers; i++) {
            Vec3 pos = new Vec3(jb.getX() + 0.5, jb.getY() + 0.12 + i * 0.28, jb.getZ() + 0.5);
            mistLayers.add(show.summonItemDisplay(pos, "mist", mistColor(i), DiscoShow.transform(0, 0, 0, 0, 1, 0)));
        }
    }

    private int mistColor(int i) {
        // presque blanc, légèrement teinté par la couleur des faisceaux
        return show.paletteColor(show.age() * 0.006f + i * 0.15f, 0.20f);
    }

    private void mist() {
        int age = show.age();
        for (int i = 0; i < mistLayers.size(); i++) {
            Entity e = show.entity(mistLayers.get(i));
            if (e == null) continue;
            // les couches tournent lentement, en sens opposés : la nappe ondule
            float dir = (i % 2 == 0) ? 1.0f : -1.0f;
            e.setYRot(Mth.wrapDegrees(dir * age * (0.5f + i * 0.25f) + i * 40.0f));
            if (age > 52 && age % 10 == 0) show.merge(mistLayers.get(i), DiscoShow.itemNbt("mist", mistColor(i)));
        }

        // volutes de fumée au ras du sol, dans la brume
        if (age % (lv.mist() >= 2 ? 3 : 6) == 0) {
            ServerLevel level = show.level();
            RandomSource rnd = show.random();
            BlockPos jb = show.jukeboxPos();
            for (int n = 0; n < 2; n++) {
                double a = rnd.nextDouble() * Math.PI * 2;
                double d = Math.sqrt(rnd.nextDouble()) * mistSize * 0.5 * 0.85;
                double x = jb.getX() + 0.5 + Math.cos(a) * d;
                double z = jb.getZ() + 0.5 + Math.sin(a) * d;
                double y = jb.getY() + 0.15;
                if (!level.getBlockState(BlockPos.containing(x, y, z)).isAir()) continue;
                level.sendParticles(ParticleTypes.WHITE_SMOKE, x, y, z, 1, 0.3, 0.02, 0.3, 0.005);
            }
        }
    }

    // --- Groove ---------------------------------------------------------------------------

    private void groove(boolean beat) {
        ServerLevel level = show.level();
        Vec3 j = Vec3.atCenterOf(show.jukeboxPos());
        int side = show.beatCount() % 2 == 0 ? 1 : -1;
        List<Mob> mobs = level.getEntitiesOfClass(Mob.class, new AABB(show.jukeboxPos()).inflate(GROOVE_RANGE),
                Entity::isAlive);
        for (Mob mob : mobs) {
            boolean hostile = mob.getType().getCategory() == MobCategory.MONSTER;
            if (hostile && lv.groove() < 2) continue;
            if (hostile) {
                // Groove II : les monstres oublient leur cible et dansent sur place
                mob.setTarget(null);
                mob.getNavigation().stop();
            }
            if (beat) {
                if (mob.onGround()) mob.getJumpControl().jump();
                Vec3 d = j.subtract(mob.position());
                Vec3 perp = new Vec3(-d.z, 0, d.x).normalize().scale(2.0 * side);
                mob.getLookControl().setLookAt(j.x + perp.x, mob.getEyeY(), j.z + perp.z);
            }
        }
    }

    // --- Euphorie -------------------------------------------------------------------------

    private void euphoria(boolean beat) {
        ServerLevel level = show.level();
        Vec3 j = Vec3.atCenterOf(show.jukeboxPos());
        RandomSource rnd = show.random();
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator() || p.position().distanceTo(j) > EUPHORIA_RANGE) continue;
            if (show.age() % 10 == 0) {
                // ambient = true, particules = false, icône = true (le joueur sait qu'il est boosté)
                p.addEffect(new MobEffectInstance(MobEffects.SPEED, 60, 0, true, false, true));
                p.addEffect(new MobEffectInstance(MobEffects.JUMP_BOOST, 60, 0, true, false, true));
                if (lv.euphoria() >= 2) {
                    p.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 60, 0, true, false, true));
                }
            }
            if (beat) {
                level.sendParticles(ParticleTypes.NOTE, p.getX(), p.getY() + 2.3, p.getZ(), 0,
                        rnd.nextInt(25) / 24.0, 0, 0, 1);
            }
        }
    }
}
