package com.discfx;

import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.JukeboxBlockEntity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/** Suit les jukebox chargés et démarre / arrête les spectacles disco. */
public final class DiscoManager {
    private static final Map<ServerLevel, Map<BlockPos, JukeboxBlockEntity>> JUKEBOXES = new HashMap<>();
    private static final Map<ServerLevel, Map<BlockPos, DiscoShow>> SHOWS = new HashMap<>();
    /** Spectacles en train de disparaître (animation de fin). */
    private static final List<DiscoShow> FADING = new ArrayList<>();
    /** Spectacles dont le jukebox a été cassé ou déchargé : traités au tick suivant. */
    private static final List<DiscoShow> PENDING_STOP = new ArrayList<>();
    /** Tags des spectacles terminés -> tick d'expiration (pour nettoyer les entités rechargées). */
    private static final Map<String, Long> DEAD_TAGS = new HashMap<>();

    /** Petites actions à exécuter plus tard (explosions du feu d'artifice). */
    private static final List<Scheduled> SCHEDULED = new ArrayList<>();

    private record Scheduled(ServerLevel level, long dueTick, Runnable action) {}

    /** Exécute {@code action} dans {@code delay} ticks (si le monde est toujours là). */
    static void schedule(ServerLevel level, int delay, Runnable action) {
        SCHEDULED.add(new Scheduled(level, serverTicks + Math.max(1, delay), action));
    }

    /** Tag propre à cette session de serveur : tout ce qui ne l'a pas est un reste à supprimer. */
    private static String sessionTag = newSessionTag();
    private static long serverTicks;

    private DiscoManager() {}

    static String sessionTag() {
        return sessionTag;
    }

    private static String newSessionTag() {
        return "djs_" + Long.toHexString(System.nanoTime() & 0xFFFFFFFFFFL);
    }

    public static void onServerStarted() {
        sessionTag = newSessionTag();
        serverTicks = 0;
    }

    public static void track(ServerLevel level, JukeboxBlockEntity jukebox) {
        JUKEBOXES.computeIfAbsent(level, l -> new HashMap<>()).put(jukebox.getBlockPos().immutable(), jukebox);
    }

    public static void untrack(ServerLevel level, JukeboxBlockEntity jukebox) {
        BlockPos pos = jukebox.getBlockPos();
        Map<BlockPos, JukeboxBlockEntity> boxes = JUKEBOXES.get(level);
        if (boxes != null && boxes.get(pos) == jukebox) {
            boxes.remove(pos);
        }
        Map<BlockPos, DiscoShow> shows = SHOWS.get(level);
        if (shows != null) {
            DiscoShow show = shows.remove(pos);
            // On ne touche pas au monde ici (on peut être en plein déchargement de chunk)
            if (show != null) PENDING_STOP.add(show);
        }
    }

    public static void tickLevel(ServerLevel level) {
        Map<BlockPos, JukeboxBlockEntity> boxes = JUKEBOXES.get(level);
        Map<BlockPos, DiscoShow> shows = SHOWS.computeIfAbsent(level, l -> new HashMap<>());

        if (boxes != null && !boxes.isEmpty()) {
            List<Map.Entry<BlockPos, JukeboxBlockEntity>> entries = new ArrayList<>(boxes.entrySet());
            for (Map.Entry<BlockPos, JukeboxBlockEntity> entry : entries) {
                BlockPos pos = entry.getKey();
                JukeboxBlockEntity jukebox = entry.getValue();

                if (jukebox.isRemoved()) {
                    boxes.remove(pos);
                    DiscoShow show = shows.remove(pos);
                    if (show != null) PENDING_STOP.add(show);
                    continue;
                }

                boolean playing = jukebox.getSongPlayer().isPlaying();
                DiscoShow show = shows.get(pos);

                if (playing && show == null) {
                    // Sans enchantement d'effet sur le disque, le jukebox joue normalement
                    var disc = jukebox.getTheItem();
                    DiscoEnchantments.Levels levels = DiscoEnchantments.read(disc);
                    if (!levels.any()) continue;
                    DiscoShow created = DiscoShow.tryStart(level, pos, levels, Tempo.of(disc, levels));
                    if (created != null) shows.put(pos, created);
                } else if (!playing && show != null) {
                    shows.remove(pos);
                    fadeOut(show);
                }
            }
        }

        for (DiscoShow show : shows.values()) {
            show.tick();
        }

        // Jukebox cassés / déchargés
        Iterator<DiscoShow> pending = PENDING_STOP.iterator();
        while (pending.hasNext()) {
            DiscoShow show = pending.next();
            if (show.level() != level) continue;
            pending.remove();
            boolean loaded = level.isLoaded(show.ballCell()) && level.isLoaded(show.jukeboxPos());
            if (loaded && !level.getBlockState(show.jukeboxPos()).is(Blocks.JUKEBOX)) {
                fadeOut(show);            // jukebox cassé : jolie disparition
            } else {
                show.stopNow(loaded);     // chunk déchargé : on supprime sans toucher au monde
                markDead(show);
            }
        }

        // Animations de disparition
        Iterator<DiscoShow> fading = FADING.iterator();
        while (fading.hasNext()) {
            DiscoShow show = fading.next();
            if (show.level() != level) continue;
            if (show.tickFade()) {
                fading.remove();
                markDead(show);
            }
        }
    }

    /** Appelé à la fin de chaque tick serveur : ménage périodique des entités orphelines. */
    public static void tickServer(MinecraftServer server) {
        serverTicks++;

        if (!SCHEDULED.isEmpty()) {
            List<Scheduled> due = new ArrayList<>();
            SCHEDULED.removeIf(s -> {
                if (s.dueTick() <= serverTicks) { due.add(s); return true; }
                return false;
            });
            for (Scheduled s : due) {
                try {
                    s.action().run();
                } catch (Exception e) {
                    DiscFx.LOGGER.warn("Action différée du spectacle disco échouée", e);
                }
            }
        }

        if (serverTicks % 100 != 0) return;

        var source = server.createCommandSourceStack().withSuppressedOutput();
        // Restes d'une session précédente (crash, arrêt brutal...)
        server.getCommands().performPrefixedCommand(source,
                "kill @e[tag=" + DiscoShow.TAG + ",tag=!" + sessionTag + "]");
        // Restes de spectacles terminés dont le chunk a été rechargé entre-temps
        Iterator<Map.Entry<String, Long>> it = DEAD_TAGS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, Long> entry = it.next();
            server.getCommands().performPrefixedCommand(source, "kill @e[tag=" + entry.getKey() + "]");
            if (serverTicks > entry.getValue()) it.remove();
        }
    }

    private static void fadeOut(DiscoShow show) {
        if (show.beginFadeOut()) {
            FADING.add(show);
        } else {
            show.stopNow(true);
            markDead(show);
        }
    }

    private static void markDead(DiscoShow show) {
        DEAD_TAGS.put(show.showTag(), serverTicks + 20 * 60 * 10); // surveillé pendant 10 minutes
    }

    public static void stopAll() {
        for (Map<BlockPos, DiscoShow> shows : SHOWS.values()) {
            for (DiscoShow show : shows.values()) show.stopNow(true);
        }
        for (DiscoShow show : FADING) show.stopNow(true);
        for (DiscoShow show : PENDING_STOP) show.stopNow(false);
        SHOWS.clear();
        FADING.clear();
        PENDING_STOP.clear();
        JUKEBOXES.clear();
        DEAD_TAGS.clear();
        SCHEDULED.clear();
    }
}
