package earthwarpbridge.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Earth Platform starts cave lava 118 blocks under sea level, or under the local ground where that is lower. So high
 * land has none within reach. Both methods already get the local ground level, the one ore depths use: leave out sea level.
 */
@Mixin(targets = "io.earthplatform.minecraft.cubic.gen.Underground", remap = false)
public class CaveLavaMixin {
    @Redirect(method = "cavity(IIII)Lnet/minecraft/world/level/block/state/BlockState;",
            at = @At(value = "INVOKE", target = "Ljava/lang/Math;min(II)I"))
    private static int earthwarpbridge$lavaUnderGround(int ground, int sea) {
        return ground;
    }

    /** Keeps dungeons out of that lava. */
    @Redirect(method = "aboveLava", at = @At(value = "INVOKE", target = "Ljava/lang/Math;min(II)I"))
    private int earthwarpbridge$dungeonsAboveLava(int ground, int sea) {
        return ground;
    }
}
