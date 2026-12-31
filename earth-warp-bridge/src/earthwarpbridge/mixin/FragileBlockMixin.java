package earthwarpbridge.mixin;

import dev.ryanhcode.sable.api.physics.callback.BlockSubLevelCollisionCallback;
import dev.ryanhcode.sable.physics.callback.BeehiveBlockCallback;
import dev.ryanhcode.sable.physics.callback.ExplosiveBlockCallback;
import dev.ryanhcode.sable.physics.callback.FragileBlockCallback;
import earthwarpbridge.ClaimGuard;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** TNT and beehives replace onHit without calling the original, so each needs its own check. */
@Mixin(value = {FragileBlockCallback.class, ExplosiveBlockCallback.class, BeehiveBlockCallback.class}, remap = false)
public class FragileBlockMixin {
    @Inject(method = "onHit", at = @At("HEAD"), cancellable = true)
    private void earthwarpbridge$check(ServerLevel level, BlockPos pos, BlockState state, Vector3d hit,
                                       CallbackInfoReturnable<BlockSubLevelCollisionCallback.CollisionResult> cir) {
        if (ClaimGuard.refusesShatter(level, pos)) {
            cir.setReturnValue(BlockSubLevelCollisionCallback.CollisionResult.NONE);
        }
    }
}
