package com.discfx;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Un spectacle disco au-dessus d'un jukebox.
 *
 * Tout ce qui est visible est vanilla côté réseau :
 *  - la boule et les faisceaux sont des "item_display" qui utilisent les modèles 3D du mod
 *    (assets/discfx/...), pleine luminosité, qu'on fait tourner tick après tick ;
 *  - une chaîne (block_display) relie la boule au plafond s'il y en a un ;
 *  - un bloc de lumière invisible éclaire vraiment la pièce ;
 *  - les reflets de la boule sont des rayons lancés depuis ses facettes : là où ils
 *    touchent un bloc, on fait apparaître une tache de lumière colorée. Comme la boule
 *    tourne, les taches balaient les murs et le sol, comme une vraie boule disco.
 */
public final class DiscoShow {
    /** Tag commun à toutes nos entités (pour le ménage). */
    static final String TAG = "discfx";

    /** Modèle de la boule (assets/discfx/items/). */
    private static final String BALL_MODEL = "disco_ball";
    /** Hauteur de la boule au-dessus du jukebox (en blocs), réduite s'il y a un plafond bas. */
    private static final int BALL_HEIGHT = 4;


    /**
     * Brouillard noir centré sur le jukebox : tout ce qui est plus loin que DARK_FOG_START
     * blocs du jukebox s'assombrit progressivement, jusqu'au noir presque complet.
     * (Coques semi-transparentes emboîtées : chaque coque traversée assombrit un peu plus.)
     */
    private static final boolean DARK_FOG_ENABLED = false;

    /**
     * Vrai brouillard noir vanilla : les joueurs qui sont à moins de VANILLA_FOG_RADIUS blocs
     * du jukebox reçoivent un effet invisible (pas d'icône, pas de particules) qui active le
     * brouillard du jeu. En sortant de la zone, il s'estompe tout seul en 1 à 2 secondes.
     *  - MobEffects.DARKNESS  : brouillard noir à ~15 blocs qui "pulse" (effet du Warden)
     *  - MobEffects.BLINDNESS : brouillard noir très serré, à ~5 blocs
     */
    private static final boolean VANILLA_FOG_ENABLED = true;
    private static final double VANILLA_FOG_RADIUS = 12.0;
    private static final Holder<MobEffect> VANILLA_FOG_EFFECT = MobEffects.DARKNESS;
    private static final double DARK_FOG_START = 7.0;   // rayon où le brouillard commence
    private static final double DARK_FOG_STEP = 1.25;   // écart entre deux coques
    private static final int DARK_FOG_SHELLS = 8;       // 8 coques ≈ 93 % de noir au bout
    private static final int DARK_FOG_IN_TICKS = 60;    // la "nuit tombe" en 3 s
    private static final float DARK_FOG_LIFT = 0.5f;    // l'entité est posée au pied du jukebox

    /**
     * Style des faisceaux :
     *  - THICK : cylindres lumineux épais
     *  - FLAT  : rubans de lumière plats, qui pivotent lentement sur eux-mêmes
     */
    private static final BeamStyle BEAM_STYLE = BeamStyle.FLAT;
    /** Style utilisé en ce moment (modifiable en jeu avec /discfx beams). */
    private static volatile BeamStyle currentBeamStyle = BEAM_STYLE;
    /** Largeur des rubans plats (en blocs). */
    private static final float FLAT_BEAM_WIDTH = 0.15f;
    /** Vitesse à laquelle les lames plates pivotent autour de leur axe (degrés par tick). */
    private static final float FLAT_BEAM_ROLL_SPEED = 1.5f;

    public enum BeamStyle {
        THICK, FLAT;

        boolean isFlat() {
            return this != THICK;
        }
    }

    /** Change le style des faisceaux ; les spectacles en cours basculent dans les 5 ticks. */
    public static void setBeamStyle(BeamStyle style) {
        currentBeamStyle = style;
    }
    /** Taches de lumière des reflets sur les blocs (murs, plafond, sol). */
    private static final boolean REFLECTIONS_ENABLED = false;
    /** Si les reflets sont activés : aussi sur le sol (false = seulement murs et plafond). */
    private static final boolean REFLECTIONS_ON_FLOOR = false;

    /** Vitesse de rotation de la boule (degrés par tick ; 4 = un tour en 4,5 s). */
    private static final double SPIN_SPEED = 4.0;
    /** Nombre de tours avant de ralentir puis repartir dans l'autre sens. */
    private static final int SPIN_TURNS = 10;
    /** Freinage sur un demi-tour, puis réaccélération sur un demi-tour dans l'autre sens. */
    private static final double SPIN_ACCEL = SPIN_SPEED * SPIN_SPEED / 360.0;

    private static final int BEAM_COUNT = 6;          // 6 faisceaux traversant la boule = 12 rayons
    private static final float BALL_SCALE = 2.2f;
    private static final float BEAM_LENGTH = 18f;     // longueur totale d'un faisceau (en blocs)
    private static final double MIRROR_RANGE = 24.0;
    private static final int APPEAR_TICKS = 20;
    private static final int FADE_TICKS = 12;

    private static final Vec3[] MIRRORS = buildMirrors(72);

    private final ServerLevel level;
    private final BlockPos jukeboxPos;
    private final BlockPos ballCell;
    private final Vec3 center;
    private final int ceilingY;          // Y du bloc plafond, ou Integer.MIN_VALUE s'il n'y en a pas
    private final String showTag;
    private final RandomSource random;

    private UUID ballId;
    private UUID chainId;
    private final UUID[] beamIds = new UUID[BEAM_COUNT];
    private final UUID[] darkIds = new UUID[DARK_FOG_SHELLS];
    private final List<UUID> allIds = new ArrayList<>();

    private boolean placedLight;
    private int age;
    /**
     * Angle de la boule en degrés, SANS retour à 0 après 360 : c'était ce retour brutal qui
     * faisait "sauter" les faisceaux à chaque tour. On ne ramène l'angle dans [-180, 180]
     * qu'au moment de le donner à l'entité.
     */
    private double spin;
    private double spinSpeed = SPIN_SPEED;   // vitesse signée (degrés / tick)
    private int spinDir = 1;                 // 1 ou -1
    private double spinTraveled;             // degrés parcourus depuis le début de la phase
    private SpinPhase spinPhase = SpinPhase.CRUISE;

    private enum SpinPhase { CRUISE, BRAKE, ACCELERATE }
    private int fadeLeft = -1;

    /** Tous les enchantements du disque. */
    private final DiscoEnchantments.Levels levels;
    /** Niveau de l'enchantement Disco : 0 = rien, 1 = boule et faisceaux, 2 = + toutes les particules. */
    private final int disco;
    /** Niveau de l'enchantement Pénombre : 1 = brouillard noir vanilla autour du jukebox. */
    private final int gloom;
    /** Durée d'un temps en ticks (Tempo : calée sur le disque, sinon 120 BPM). */
    private final double beatPeriod;
    /** Décalage avant le premier temps (intro / blanc au début du morceau), en ticks. */
    private final int beatOffset;
    private int beatCount = -1;
    private boolean beatThisTick;
    /** Les autres effets (stroboscope, projecteurs, piste de danse...). */
    private final DiscoExtras extras;
    /** Effets de scène (pyrotechnie, onde de choc, égaliseur...). */
    private final StageEffects stage;

    private DiscoShow(ServerLevel level, BlockPos jukeboxPos, BlockPos ballCell, int ceilingY,
                      DiscoEnchantments.Levels levels, Tempo.Rhythm rhythm) {
        this.level = level;
        this.jukeboxPos = jukeboxPos.immutable();
        this.ballCell = ballCell.immutable();
        this.center = Vec3.atCenterOf(ballCell);
        this.ceilingY = ceilingY;
        this.levels = levels;
        this.disco = levels.disco();
        this.gloom = levels.gloom();
        this.beatPeriod = rhythm.periodTicks();
        this.beatOffset = rhythm.offsetTicks();
        this.random = level.getRandom();
        this.showTag = "dj_" + Long.toHexString(random.nextLong() & 0xFFFFFFFFFFFFL);
        this.extras = new DiscoExtras(this, levels);
        this.stage = new StageEffects(this, levels);
    }

    // ---------------------------------------------------------------------------------
    // Démarrage
    // ---------------------------------------------------------------------------------

    /**
     * Crée le spectacle selon les enchantements du disque (renvoie null s'il n'y a rien à faire).
     * Les effets sont indépendants : Pénombre seule donne le brouillard sans la boule.
     */
    public static DiscoShow tryStart(ServerLevel level, BlockPos jukeboxPos, DiscoEnchantments.Levels levels,
                                     Tempo.Rhythm rhythm) {
        if (!levels.any()) return null;
        int ceiling = -1;
        for (int dy = 1; dy <= 16; dy++) {
            if (!isFreeSpace(level.getBlockState(jukeboxPos.above(dy)))) {
                ceiling = dy;
                break;
            }
        }
        if (ceiling == 1) {
            // bloc juste au-dessus : pas de place pour la boule, on garde seulement le brouillard
            levels = levels.withoutDisco();
            if (!levels.any()) return null;
        }

        int height = ceiling == -1 ? BALL_HEIGHT : Math.max(1, Math.min(BALL_HEIGHT, ceiling - 1));
        BlockPos ballCell = jukeboxPos.above(height);
        int ceilingY = ceiling == -1 ? Integer.MIN_VALUE : jukeboxPos.getY() + ceiling;

        DiscoShow show = new DiscoShow(level, jukeboxPos, ballCell, ceilingY, levels, rhythm);
        try {
            show.spawn();
        } catch (Exception e) {
            DiscFx.LOGGER.error("Impossible de lancer la boule disco en {}", jukeboxPos, e);
            show.discardAll();
            return null;
        }
        return show;
    }

    private static boolean isFreeSpace(BlockState state) {
        return state.isAir() || state.is(Blocks.LIGHT);
    }

    private void spawn() {
        if (disco >= 1) spawnBallAndBeams();
        extras.spawn();
        stage.spawn();
        if (DARK_FOG_ENABLED) spawnDarkFog();
    }

    /** Disco I et plus : la boule, sa chaîne, sa lumière et les faisceaux. */
    private void spawnBallAndBeams() {
        // Vraie lumière dans la pièce
        BlockState current = level.getBlockState(ballCell);
        if (current.isAir()) {
            level.setBlock(ballCell, Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, 15), 3);
            placedLight = true;
        } else if (current.is(Blocks.LIGHT)) {
            placedLight = true; // reste d'une session précédente : on le récupère
        }

        // La boule (taille 0 au départ, elle "pousse" ensuite)
        ballId = summonItemDisplay(center, BALL_MODEL, -1, transform(0, 0, 0, 0, 0, 0));

        // La chaîne jusqu'au plafond
        if (ceilingY != Integer.MIN_VALUE) {
            double top = center.y + 0.5;
            double length = ceilingY - top;
            if (length > 0.15) {
                chainId = newId();
                run(String.format(Locale.ROOT,
                        "summon minecraft:block_display %.3f %.3f %.3f {UUID:%s,Tags:[\"%s\",\"%s\",\"%s\"],"
                                + "block_state:{Name:\"minecraft:iron_chain\"},view_range:2.0f,"
                                + "%s}",
                        center.x, top, center.z, uuidNbt(chainId), TAG, DiscoManager.sessionTag(), showTag,
                        transform(-0.5f, 0f, -0.5f, 1f, (float) length, 1f)));
            }
        }

        // Les faisceaux
        for (int i = 0; i < BEAM_COUNT; i++) {
            beamIds[i] = summonItemDisplay(center, beamModel(), beamColor(i), transform(0, 0, 0, 0, 0, BEAM_LENGTH * 0.2f));
        }

        level.playSound(null, ballCell, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.RECORDS, 2.0f, 0.8f);
        if (disco >= 2) {
            level.sendParticles(ParticleTypes.END_ROD, center.x, center.y, center.z, 40, 0.3, 0.3, 0.3, 0.12);
        }
    }

    // ---------------------------------------------------------------------------------
    // Animation
    // ---------------------------------------------------------------------------------

    public void tick() {
        age++;
        updateSpin();

        // Pas de temps pendant le décalage du début, puis un temps toutes les beatPeriod ticks
        int index = age < beatOffset ? -1 : (int) Math.floor((age - beatOffset) / beatPeriod);
        beatThisTick = index >= 0 && index != beatCount;
        beatCount = index;

        if (age == 2) {
            // Laisse 2 ticks aux clients pour recevoir les entités, puis animation d'apparition
            merge(ballId, interpolated(transform(0, 0, 0, BALL_SCALE, BALL_SCALE, BALL_SCALE), APPEAR_TICKS));
            for (int i = 0; i < BEAM_COUNT; i++) {
                merge(beamIds[i], beamItem(i) + "," + interpolated(beamTransform(i, beamWidth()), APPEAR_TICKS));
            }
            if (DARK_FOG_ENABLED) {
                // Les coques se resserrent jusqu'à leur rayon : l'obscurité se referme autour de la fête
                for (int i = 0; i < DARK_FOG_SHELLS; i++) {
                    merge(darkIds[i], interpolated(darkTransform(darkRadius(i)), DARK_FOG_IN_TICKS));
                }
            }
        }


        spinEntities();

        boolean beat = beatThisTick;
        if (age > APPEAR_TICKS + 2 && (age % 5 == 0)) {
            // Couleurs qui défilent + "pulsation" des faisceaux sur le temps
            float width = beat ? beamWidth() * beamPulse() : beamWidth();
            for (int i = 0; i < BEAM_COUNT; i++) {
                merge(beamIds[i], beamItem(i) + "," + interpolated(beamTransform(i, width), 5));
            }
        }

        if (age > 4) {
            if (disco >= 2) {
                // Disco II : toutes les particules
                if (REFLECTIONS_ENABLED && age % 2 == 0) reflections(age % 4 == 0 ? 0 : 1);
                glitter();
                orbit();
                if (beat) beatEffects();
                if (age % 4 == 0) jukeboxSwirl();
            }
            // Pénombre : le brouillard noir vanilla
            if (VANILLA_FOG_ENABLED && gloom >= 1 && age % 10 == 0) applyVanillaFog();
        }

        extras.tick(beat);
        stage.tick(beat);
    }

    /** Donne l'effet de brouillard (40 ticks, renouvelé toutes les 10) aux joueurs dans la zone. */
    private void applyVanillaFog() {
        Vec3 c = Vec3.atCenterOf(jukeboxPos);
        double r2 = VANILLA_FOG_RADIUS * VANILLA_FOG_RADIUS;
        for (ServerPlayer player : level.players()) {
            if (player.isSpectator() || player.distanceToSqr(c) > r2) continue;
            // ambient = true, particules = false, icône = false
            player.addEffect(new MobEffectInstance(VANILLA_FOG_EFFECT, 40, 0, true, false, false));
        }
    }

    /**
     * Le brouillard noir : des coques octogonales emboîtées, centrées sur le jukebox.
     * L'entité est posée au pied du jukebox (le jeu ne dessine une entité que si le morceau de
     * chunk où elle se trouve est affiché : sous terre, elle était invisible). On ne donne pas de
     * width/height : à 0, le jeu ne fait pas de "culling" sur l'entité et la dessine toujours.
     */
    private void spawnDarkFog() {
        Vec3 c = Vec3.atCenterOf(jukeboxPos);
        for (int i = 0; i < DARK_FOG_SHELLS; i++) {
            UUID id = newId();
            darkIds[i] = id;
            run(String.format(Locale.ROOT,
                    "summon minecraft:item_display %.3f %.3f %.3f {UUID:%s,Tags:[\"%s\",\"%s\",\"%s\"],%s,"
                            + "view_range:16.0f,%s}",
                    c.x, c.y - DARK_FOG_LIFT, c.z, uuidNbt(id), TAG, DiscoManager.sessionTag(), showTag,
                    itemNbt("dark_fog", -1), darkTransform(darkRadius(i) * 5)));
        }
    }

    private static double darkRadius(int i) {
        return DARK_FOG_START + i * DARK_FOG_STEP;
    }

    private static String darkTransform(double radius) {
        float s = (float) (radius * 2.0); // le modèle fait 1 bloc de côté
        return transform(0, DARK_FOG_LIFT, 0, s, s, s);
    }

    private boolean isDark(UUID id) {
        for (UUID d : darkIds) if (id.equals(d)) return true;
        return false;
    }


    /**
     * Rotation de la boule : SPIN_TURNS tours à vitesse constante, puis freinage en douceur
     * sur un demi-tour, arrêt, réaccélération dans l'autre sens sur un demi-tour, et on recommence.
     */
    private void updateSpin() {
        switch (spinPhase) {
            case CRUISE -> {
                spinSpeed = spinDir * SPIN_SPEED;
                spinTraveled += SPIN_SPEED;
                if (spinTraveled >= SPIN_TURNS * 360.0) {
                    spinPhase = SpinPhase.BRAKE;
                }
            }
            case BRAKE -> {
                double speed = Math.abs(spinSpeed) - SPIN_ACCEL;
                if (speed <= 0) {
                    spinDir = -spinDir;
                    spinSpeed = 0;
                    spinPhase = SpinPhase.ACCELERATE;
                } else {
                    spinSpeed = spinDir * speed;
                }
            }
            case ACCELERATE -> {
                double speed = Math.abs(spinSpeed) + SPIN_ACCEL;
                if (speed >= SPIN_SPEED) {
                    speed = SPIN_SPEED;
                    spinTraveled = 0;
                    spinPhase = SpinPhase.CRUISE;
                }
                spinSpeed = spinDir * speed;
            }
        }
        spin += spinSpeed;
    }

    private void spinEntities() {
        Entity ball = entity(ballId);
        if (ball != null) ball.setYRot(Mth.wrapDegrees((float) spin));

        for (int i = 0; i < BEAM_COUNT; i++) {
            Entity beam = entity(beamIds[i]);
            if (beam == null) continue;
            float yaw = Mth.wrapDegrees((float) (spin * 1.25 + i * (180.0 / BEAM_COUNT)));
            float pitch = 50.0f * (float) Math.sin(age * 0.045 + i * 1.3);
            beam.setYRot(yaw);
            beam.setXRot(pitch);
        }
    }

    /** Taches de lumière colorées projetées par les facettes de la boule. */
    private void reflections(int parity) {
        double angle = Math.toRadians(spin);
        double cos = Math.cos(angle);
        double sin = Math.sin(angle);
        float hueShift = age * 0.004f;

        for (int k = parity; k < MIRRORS.length; k += 2) {
            Vec3 m = MIRRORS[k];
            Vec3 dir = new Vec3(m.x * cos - m.z * sin, m.y, m.x * sin + m.z * cos);
            Vec3 from = center.add(dir.scale(0.75));
            Vec3 to = center.add(dir.scale(MIRROR_RANGE));

            BlockHitResult hit = level.clip(new ClipContext(from, to,
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
            if (hit.getType() != HitResult.Type.BLOCK) continue;
            if (!REFLECTIONS_ON_FLOOR && hit.getDirection() == Direction.UP) continue;

            Vec3 p = hit.getLocation().subtract(dir.scale(0.08));
            // ~1 facette sur 5 renvoie de la lumière blanche, les autres sont colorées
            int color = (k % 5 == 0) ? 0xFFFFFF : paletteColor((k / (float) MIRRORS.length) + hueShift, 0.85f);
            level.sendParticles(new DustParticleOptions(color, 1.4f), p.x, p.y, p.z, 1, 0, 0, 0, 0);
        }
    }

    /** Paillettes qui tombent de la boule. */
    private void glitter() {
        if (random.nextInt(2) == 0) {
            level.sendParticles(ParticleTypes.END_ROD, center.x, center.y - 0.3, center.z, 1, 0.35, 0.2, 0.35, 0.01);
        }
        if (random.nextInt(3) == 0) {
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, center.x, center.y, center.z, 2, 0.45, 0.45, 0.45, 0.05);
        }
    }

    /** Anneau de particules colorées qui tourne autour de la boule. */
    private void orbit() {
        int points = 4;
        double radius = 1.3;
        for (int i = 0; i < points; i++) {
            double a = age * 0.15 + i * (Math.PI * 2 / points);
            double x = center.x + Math.cos(a) * radius;
            double z = center.z + Math.sin(a) * radius;
            double y = center.y + Math.sin(age * 0.1 + i) * 0.35;
            int color = paletteColor(age * 0.01f + i / (float) points, 1.0f);
            level.sendParticles(new DustParticleOptions(color, 1.0f), x, y, z, 1, 0, 0, 0, 0);
        }
    }

    /** Sur chaque temps : explosion d'étincelles et notes de musique. */
    private void beatEffects() {
        level.sendParticles(ParticleTypes.FIREWORK, center.x, center.y, center.z, 10, 0.2, 0.2, 0.2, 0.12);

        Vec3 top = Vec3.atCenterOf(jukeboxPos).add(0, 0.7, 0);
        // count = 0 : le premier décalage sert de "couleur" de la note
        level.sendParticles(ParticleTypes.NOTE, top.x + (random.nextDouble() - 0.5) * 0.6, top.y,
                top.z + (random.nextDouble() - 0.5) * 0.6, 0, random.nextInt(25) / 24.0, 0, 0, 1);

        if (beatCount % 4 == 0) {
            // Gros "drop" toutes les 4 mesures
            level.sendParticles(ParticleTypes.END_ROD, center.x, center.y, center.z, 30, 0.1, 0.1, 0.1, 0.25);
            level.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, center.x, center.y - 0.5, center.z, 25, 0.6, 0.3, 0.6, 0.35);
        }
    }

    /** Volutes colorées qui montent du jukebox vers la boule. */
    private void jukeboxSwirl() {
        Vec3 base = Vec3.atCenterOf(jukeboxPos).add(0, 0.6, 0);
        for (int i = 0; i < 2; i++) {
            double a = age * 0.2 + i * Math.PI;
            int color = paletteColor(age * 0.013f + i * 0.5f, 0.9f);
            // couleur ARGB : alpha à 0xFF sinon la particule est invisible
            level.sendParticles(ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT, 0xFF000000 | color),
                    base.x + Math.cos(a) * 0.5, base.y, base.z + Math.sin(a) * 0.5, 1, 0, 0, 0, 0);
        }
    }

    // ---------------------------------------------------------------------------------
    // Arrêt
    // ---------------------------------------------------------------------------------

    /**
     * Lance la disparition animée (la boule rétrécit). Renvoie true si l'animation a démarré
     * et qu'il faut appeler {@link #tickFade()} jusqu'à ce qu'il renvoie true.
     */
    public boolean beginFadeOut() {
        restoreLight();
        extras.cleanup(true);
        if (disco >= 2) {
            level.sendParticles(ParticleTypes.END_ROD, center.x, center.y, center.z, 25, 0.2, 0.2, 0.2, 0.15);
        }
        if (disco >= 1) {
            level.playSound(null, ballCell, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.RECORDS, 1.5f, 1.2f);
        }
        for (int i = 0; i < DARK_FOG_SHELLS; i++) {
            // l'obscurité se dissipe vers l'extérieur
            merge(darkIds[i], interpolated(darkTransform(darkRadius(i) * 5), FADE_TICKS - 2));
        }
        for (UUID id : allIds) {
            if (id.equals(chainId) || isDark(id)) continue;
            merge(id, interpolated(transform(0, 0, 0, 0, 0, 0), FADE_TICKS - 2));
        }
        fadeLeft = FADE_TICKS;
        return true;
    }

    /** Une étape de disparition ; renvoie true quand c'est fini. */
    public boolean tickFade() {
        spin += spinDir * 8.0; // la boule accélère en disparaissant
        Entity ball = entity(ballId);
        if (ball != null) ball.setYRot(Mth.wrapDegrees((float) spin));
        if (--fadeLeft <= 0) {
            discardAll();
            return true;
        }
        return false;
    }

    /** Arrêt immédiat. {@code touchWorld} = false quand le chunk est en train d'être déchargé. */
    public void stopNow(boolean touchWorld) {
        if (touchWorld) restoreLight();
        extras.cleanup(touchWorld);
        discardAll();
    }

    public String showTag() {
        return showTag;
    }

    public ServerLevel level() {
        return level;
    }

    public BlockPos jukeboxPos() {
        return jukeboxPos;
    }

    public BlockPos ballCell() {
        return ballCell;
    }

    void restoreLight() {
        if (placedLight && level.isLoaded(ballCell) && level.getBlockState(ballCell).is(Blocks.LIGHT)) {
            level.setBlock(ballCell, Blocks.AIR.defaultBlockState(), 3);
        }
        placedLight = false;
    }

    private void discardAll() {
        for (UUID id : allIds) {
            Entity e = entity(id);
            if (e != null) e.discard();
        }
        allIds.clear();
    }

    // ---------------------------------------------------------------------------------
    // Utilitaires
    // ---------------------------------------------------------------------------------

    Entity entity(UUID id) {
        if (id == null) return null;
        Entity e = level.getEntity(id);
        return (e == null || e.isRemoved()) ? null : e;
    }

    UUID newId() {
        UUID id = UUID.randomUUID();
        allIds.add(id);
        return id;
    }

    UUID summonItemDisplay(Vec3 pos, String model, int color, String transformation) {
        UUID id = newId();
        run(String.format(Locale.ROOT,
                "summon minecraft:item_display %.3f %.3f %.3f {UUID:%s,Tags:[\"%s\",\"%s\",\"%s\"],%s,"
                        + "brightness:{sky:15,block:15},view_range:3.0f,teleport_duration:3,%s}",
                pos.x, pos.y, pos.z, uuidNbt(id), TAG, DiscoManager.sessionTag(), showTag,
                itemNbt(model, color), transformation));
        return id;
    }

    private String beamItem(int i) {
        return itemNbt(beamModel(), beamColor(i));
    }

    private static String beamModel() {
        return currentBeamStyle.isFlat() ? "beam_flat" : "beam";
    }

    private static float beamWidth() {
        return switch (currentBeamStyle) {
            case THICK -> 2.5f;
            case FLAT -> FLAT_BEAM_WIDTH;
        };
    }

    /** Grossissement sur chaque temps. */
    private static float beamPulse() {
        return currentBeamStyle.isFlat() ? 1.4f : 1.6f;
    }

    private int beamColor(int i) {
        return paletteColor(age * 0.006f + i / (float) BEAM_COUNT, 1.0f);
    }

    private String beamTransform(int i, float width) {
        if (!currentBeamStyle.isFlat()) {
            return transform(0, 0, 0, width, width, BEAM_LENGTH);
        }
        // Lame plate : on l'étire en largeur (X) et en longueur (Z), puis on la fait pivoter
        // autour de son axe (Z) ; chaque lame a un angle de départ différent.
        double roll = Math.toRadians(i * (180.0 / BEAM_COUNT) + age * FLAT_BEAM_ROLL_SPEED);
        float qz = (float) Math.sin(roll / 2), qw = (float) Math.cos(roll / 2);
        return String.format(Locale.ROOT,
                "transformation:{left_rotation:[0f,0f,%.5ff,%.5ff],right_rotation:[0f,0f,0f,1f],"
                        + "translation:[0f,0f,0f],scale:[%.4ff,1f,%.4ff]}",
                qz, qw, width, BEAM_LENGTH);
    }

    static String itemNbt(String model, int color) {
        String dyed = color >= 0 ? ",\"minecraft:dyed_color\":" + color : "";
        return "item:{id:\"minecraft:paper\",count:1,components:{\"minecraft:item_model\":\""
                + DiscFx.MOD_ID + ":" + model + "\"" + dyed + "}}";
    }

    static String transform(float tx, float ty, float tz, float sx, float sy, float sz) {
        return String.format(Locale.ROOT,
                "transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],"
                        + "translation:[%.4ff,%.4ff,%.4ff],scale:[%.4ff,%.4ff,%.4ff]}",
                tx, ty, tz, sx, sy, sz);
    }

    static String interpolated(String data, int ticks) {
        return data + ",start_interpolation:0,interpolation_duration:" + ticks;
    }

    void merge(UUID id, String data) {
        if (id == null || entity(id) == null) return;
        run("data merge entity " + id + " {" + data + "}");
    }

    void run(String command) {
        MinecraftServer server = level.getServer();
        server.getCommands().performPrefixedCommand(
                server.createCommandSourceStack().withLevel(level).withSuppressedOutput(), command);
    }

    static String uuidNbt(UUID id) {
        long most = id.getMostSignificantBits();
        long least = id.getLeastSignificantBits();
        return "[I;" + (int) (most >> 32) + "," + (int) most + "," + (int) (least >> 32) + "," + (int) least + "]";
    }

    /** Couleur néon qui défile ({@code t} : 0..1 = un tour de l'arc-en-ciel). */
    int paletteColor(float t, float saturation) {
        return hsv(t - (float) Math.floor(t), saturation, 1.0f);
    }

    // Accès pour DiscoExtras
    Vec3 center() { return center; }
    int age() { return age; }
    double spin() { return spin; }
    int beatCount() { return beatCount; }
    /** Temps écoulé en nombre de temps (avec décimales), négatif pendant le décalage du début. */
    double beatTime() { return (age - beatOffset) / beatPeriod; }
    RandomSource random() { return random; }
    int ceilingY() { return ceilingY; }
    String sessionAndShowTags() {
        return "Tags:[\"" + TAG + "\",\"" + DiscoManager.sessionTag() + "\",\"" + showTag + "\"]";
    }

    /** Supprime tout de suite une entité du spectacle. */
    void discard(UUID id) {
        Entity e = entity(id);
        if (e != null) e.discard();
        allIds.remove(id);
    }

    /** Teinte/saturation/valeur -> RGB (0xRRGGBB). */
    static int hsv(float h, float s, float v) {
        h = h - (float) Math.floor(h);
        float r, g, b;
        int i = (int) (h * 6.0f);
        float f = h * 6.0f - i;
        float p = v * (1 - s), q = v * (1 - f * s), t = v * (1 - (1 - f) * s);
        switch (i % 6) {
            case 0 -> { r = v; g = t; b = p; }
            case 1 -> { r = q; g = v; b = p; }
            case 2 -> { r = p; g = v; b = t; }
            case 3 -> { r = p; g = q; b = v; }
            case 4 -> { r = t; g = p; b = v; }
            default -> { r = v; g = p; b = q; }
        }
        return ((int) (r * 255) << 16) | ((int) (g * 255) << 8) | (int) (b * 255);
    }

    /** Directions des facettes : répartition uniforme sur la sphère (spirale de Fibonacci). */
    private static Vec3[] buildMirrors(int n) {
        Vec3[] out = new Vec3[n];
        double golden = Math.PI * (3 - Math.sqrt(5));
        for (int i = 0; i < n; i++) {
            double y = 1 - (i + 0.5) * 2.0 / n;
            double r = Math.sqrt(1 - y * y);
            double a = golden * i;
            out[i] = new Vec3(Math.cos(a) * r, y, Math.sin(a) * r);
        }
        return out;
    }
}
