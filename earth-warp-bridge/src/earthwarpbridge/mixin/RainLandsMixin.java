package earthwarpbridge.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import earthwarpbridge.LocalRain;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Local rain fills cauldrons, and local snow settles. */
@Mixin(ServerLevel.class)
public class RainLandsMixin {
    @ModifyExpressionValue(method = "tickPrecipitation", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;isRaining()Z"))
    private boolean earthwarpbridge$localRain(boolean raining, @Local(argsOnly = true) BlockPos pos) {
        return raining || LocalRain.at((ServerLevel) (Object) this, pos);
    }
}
