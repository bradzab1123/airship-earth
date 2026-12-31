package earthwarpbridge.mixin;

import dev.simulated_team.simulated.network.packets.AssemblePacket;
import earthwarpbridge.ClaimGuard;
import foundry.veil.api.network.handler.ServerPacketContext;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = AssemblePacket.class, remap = false)
public class AssemblePacketMixin {
    @Shadow @Final private BlockPos pos;

    @Inject(method = "handle", at = @At("HEAD"), cancellable = true)
    private void earthwarpbridge$before(ServerPacketContext context, CallbackInfo ci) {
        if (ClaimGuard.refusesLever(context.player(), this.pos)) {
            ci.cancel();
        }
    }

    @Inject(method = "handle", at = @At("RETURN"))
    private void earthwarpbridge$after(ServerPacketContext context, CallbackInfo ci) {
        ClaimGuard.takePuller();
    }
}
