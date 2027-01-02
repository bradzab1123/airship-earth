package earthwarpbridge.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import earthwarpbridge.LocalRain;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Mobs, farmland, fishing and tridents all ask isRainingAt. The checks for shelter and snow after this one still run. */
@Mixin(Level.class)
public class RainingAtMixin {
    @ModifyExpressionValue(method = "isRainingAt", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;isRaining()Z"))
    private boolean earthwarpbridge$localRain(boolean raining, @Local(argsOnly = true) BlockPos pos) {
        return raining || LocalRain.at((Level) (Object) this, pos);
    }
}
