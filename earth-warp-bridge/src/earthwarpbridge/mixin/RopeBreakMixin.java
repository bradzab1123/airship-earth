package earthwarpbridge.mixin;

import dev.simulated_team.simulated.content.blocks.rope.strand.server.RopeAttachment;
import dev.simulated_team.simulated.content.blocks.rope.strand.server.RopeAttachmentPoint;
import dev.simulated_team.simulated.content.blocks.rope.strand.server.ServerLevelRopeManager;
import dev.simulated_team.simulated.content.blocks.rope.strand.server.ServerRopeStrand;
import dev.simulated_team.simulated.network.packets.RopeBreakPacket;
import earthwarpbridge.ClaimGuard;
import foundry.veil.api.network.handler.ServerPacketContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Breaking a rope sends its own packet, from any distance. Both ends must be the player's to touch. */
@Mixin(value = RopeBreakPacket.class, remap = false)
public class RopeBreakMixin {
    @Inject(method = "handle", at = @At("HEAD"), cancellable = true)
    private void earthwarpbridge$check(ServerPacketContext context, CallbackInfo ci) {
        ServerRopeStrand rope = ServerLevelRopeManager.getOrCreate(context.player().serverLevel()).getStrand(((RopeBreakPacket) (Object) this).uuid());
        if (rope == null) {
            return;
        }
        RopeAttachment start = rope.getAttachment(RopeAttachmentPoint.START);
        RopeAttachment end = rope.getAttachment(RopeAttachmentPoint.END);
        if (ClaimGuard.refusesTouch(context.player(), start == null ? null : start.blockAttachment(), end == null ? null : end.blockAttachment())) {
            ci.cancel();
        }
    }
}
