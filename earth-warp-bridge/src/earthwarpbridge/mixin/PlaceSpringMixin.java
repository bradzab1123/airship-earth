package earthwarpbridge.mixin;

import dev.simulated_team.simulated.network.packets.PlaceSpringPacket;
import earthwarpbridge.ClaimGuard;
import foundry.veil.api.network.handler.ServerPacketContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = PlaceSpringPacket.class, remap = false)
public class PlaceSpringMixin {
    @Inject(method = "handle", at = @At("HEAD"), cancellable = true)
    private void earthwarpbridge$check(ServerPacketContext context, CallbackInfo ci) {
        PlaceSpringPacket self = (PlaceSpringPacket) (Object) this;
        if (ClaimGuard.refusesPlacing(context.player(), self.parentPos().relative(self.parentFacing()), self.childPos().relative(self.childFacing()))) {
            ci.cancel();
        }
    }
}
