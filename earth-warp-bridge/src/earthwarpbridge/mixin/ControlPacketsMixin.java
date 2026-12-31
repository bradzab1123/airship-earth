package earthwarpbridge.mixin;

import dev.eriksonn.aeronautics.network.packets.LevititeCatalystCrystallizationPacket;
import dev.simulated_team.simulated.network.packets.SteeringWheelPacket;
import dev.simulated_team.simulated.network.packets.ThrottleLeverSignalPacket;
import dev.simulated_team.simulated.network.packets.helpers.SimBlockEntityConfigurationPacket;
import dev.simulated_team.simulated.network.packets.linked_typewriter.TypewriterKeyInteractionPacket;
import dev.simulated_team.simulated.network.packets.linked_typewriter.TypewriterKeySavePacket;
import dev.simulated_team.simulated.network.packets.name_plate.NameplateChangeNamePacket;
import earthwarpbridge.ClaimGuard;
import foundry.veil.api.network.handler.ServerPacketContext;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** These controls send their own packet instead of a normal right click, so the claims mod never sees them. */
@Mixin(value = {SteeringWheelPacket.class, ThrottleLeverSignalPacket.class, SimBlockEntityConfigurationPacket.class,
        TypewriterKeyInteractionPacket.class, TypewriterKeySavePacket.class, NameplateChangeNamePacket.class,
        LevititeCatalystCrystallizationPacket.class}, remap = false)
public class ControlPacketsMixin {
    @Inject(method = "handle", at = @At("HEAD"), cancellable = true)
    private void earthwarpbridge$check(ServerPacketContext context, CallbackInfo ci) {
        BlockPos pos = switch ((Object) this) {
            case SteeringWheelPacket p -> p.pos();
            case ThrottleLeverSignalPacket p -> p.pos();
            case SimBlockEntityConfigurationPacket<?> p -> p.getPos();
            case TypewriterKeyInteractionPacket p -> p.interactionPos();
            case TypewriterKeySavePacket p -> p.pos();
            case NameplateChangeNamePacket p -> p.controllerPos();
            case LevititeCatalystCrystallizationPacket p -> p.pos();
            default -> null;
        };
        if (ClaimGuard.refusesTouch(context.player(), pos)) {
            ci.cancel();
        }
    }
}
