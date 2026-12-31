package earthwarpbridge.mixin;

import dev.ryanhcode.offroad.handlers.server.MultiMiningServerManager;
import dev.ryanhcode.offroad.handlers.server.MultiMiningSupplier;
import earthwarpbridge.ClaimGuard;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = MultiMiningServerManager.class, remap = false)
public class MultiMiningMixin {
    @Inject(method = "addOrRefreshPos", at = @At("HEAD"), cancellable = true)
    private static void earthwarpbridge$check(Level level, BlockPos pos, MultiMiningSupplier drill, CallbackInfoReturnable<Boolean> cir) {
        if (ClaimGuard.refusesDrill(level, pos, drill.getLocation())) {
            cir.setReturnValue(false);
        }
    }
}
