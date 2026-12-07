package com.discfx.mixin;

import com.discfx.DiscoManager;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.JukeboxBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;

/**
 * NeoForge uniquement : NeoForge appelle onLoad() sur chaque block entity quand il est ajouté au
 * monde (chunk chargé ou bloc posé). On s'en sert pour signaler les jukebox à DiscoManager
 * (sur Fabric, c'est l'événement ServerBlockEntityEvents.BLOCK_ENTITY_LOAD qui fait ce travail).
 * Le déchargement est détecté par DiscoManager lui-même (jukebox.isRemoved()).
 */
@Mixin(JukeboxBlockEntity.class)
public abstract class JukeboxBlockEntityMixin extends BlockEntity {

    private JukeboxBlockEntityMixin(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (this.level instanceof ServerLevel serverLevel) {
            DiscoManager.track(serverLevel, (JukeboxBlockEntity) (Object) this);
        }
    }
}
