package com.discfx;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.Locale;

/**
 * Commandes (les messages sont traduits via assets/discfx/lang) :
 *  - /discfx tempo {@literal <bpm>} [delay]   : règle le rythme du disque tenu en main (delay en secondes)
 *  - /discfx tempo clear           : retire ce réglage du disque
 *  - /discfx spotlight particles on | off : cercle de particules aux pieds (désactivé par défaut)
 *  - /discfx beams thick | ribbon  : style des faisceaux, en direct (pour tester)
 * (Pas de restriction de permission : prévu pour jouer entre amis.)
 */
public final class DiscoCommands {
    private DiscoCommands() {}

    /** Appelé par Fabric et NeoForge au moment d'enregistrer les commandes. */
    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        {
            dispatcher.register(Commands.literal("discfx")
                    .then(Commands.literal("tempo")
                            .then(Commands.literal("clear").executes(DiscoCommands::clearTempo))
                            .then(Commands.argument("bpm", DoubleArgumentType.doubleArg(20, 400))
                                    .executes(ctx -> setTempo(ctx, 0.0))
                                    .then(Commands.argument("delay", DoubleArgumentType.doubleArg(0, 120))
                                            .executes(ctx -> setTempo(ctx, DoubleArgumentType.getDouble(ctx, "delay"))))))
                    .then(Commands.literal("spotlight")
                            .then(Commands.literal("particles")
                                    .then(Commands.literal("on").executes(ctx -> spotParticles(ctx, true)))
                                    .then(Commands.literal("off").executes(ctx -> spotParticles(ctx, false)))))
                    .then(Commands.literal("beams")
                            .then(style("thick", DiscoShow.BeamStyle.THICK))
                            .then(style("ribbon", DiscoShow.BeamStyle.FLAT))));
        }
    }

    private static LiteralArgumentBuilder<CommandSourceStack> style(String name, DiscoShow.BeamStyle style) {
        return Commands.literal(name).executes(ctx -> {
            DiscoShow.setBeamStyle(style);
            ctx.getSource().sendSuccess(() -> Component.translatable("commands.discfx.beams." + name), false);
            return 1;
        });
    }

    private static int spotParticles(CommandContext<CommandSourceStack> ctx, boolean enabled) {
        DiscoExtras.setSpotParticles(enabled);
        ctx.getSource().sendSuccess(() -> Component.translatable(
                enabled ? "commands.discfx.spotlight.particles.on" : "commands.discfx.spotlight.particles.off"), false);
        return 1;
    }

    private static int setTempo(CommandContext<CommandSourceStack> ctx, double delay) throws CommandSyntaxException {
        ItemStack disc = heldDisc(ctx);
        if (disc == null) return 0;
        double bpm = DoubleArgumentType.getDouble(ctx, "bpm");
        Tempo.store(disc, bpm, delay);
        String bpmText = String.format(Locale.ROOT, "%.1f", bpm);
        String delayText = String.format(Locale.ROOT, "%.2f", delay);
        ctx.getSource().sendSuccess(() -> Component.translatable("commands.discfx.tempo.set", bpmText, delayText), false);
        return 1;
    }

    private static int clearTempo(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ItemStack disc = heldDisc(ctx);
        if (disc == null) return 0;
        Tempo.clear(disc);
        ctx.getSource().sendSuccess(() -> Component.translatable("commands.discfx.tempo.cleared"), false);
        return 1;
    }

    /** Le disque tenu en main (n'importe quel objet jouable dans un jukebox), ou null avec un message. */
    private static ItemStack heldDisc(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        ItemStack stack = player.getMainHandItem();
        if (stack.isEmpty() || !stack.has(DataComponents.JUKEBOX_PLAYABLE)) {
            ctx.getSource().sendFailure(Component.translatable("commands.discfx.no_disc"));
            return null;
        }
        return stack;
    }
}
