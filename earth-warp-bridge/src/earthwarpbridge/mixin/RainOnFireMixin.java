package earthwarpbridge.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import earthwarpbridge.LocalRain;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.FireBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Fire asks whether it rains at all before it asks whether it rains here, so let it get to the second question. */
@Mixin(FireBlock.class)
public class RainOnFireMixin {
    @ModifyExpressionValue(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;isRaining()Z"))
    private boolean earthwarpbridge$localRain(boolean raining, @Local(argsOnly = true) ServerLevel level) {
        return raining || LocalRain.anywhere(level);
    }
}
