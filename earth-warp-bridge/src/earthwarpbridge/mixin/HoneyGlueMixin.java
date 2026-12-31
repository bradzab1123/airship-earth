package earthwarpbridge.mixin;

import dev.simulated_team.simulated.network.packets.honey_glue.HoneyGlueChangeBoundsPacket;
import dev.simulated_team.simulated.network.packets.honey_glue.HoneyGlueSpawnPacket;
import earthwarpbridge.ClaimGuard;
import foundry.veil.api.network.handler.PacketContext;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = {HoneyGlueSpawnPacket.class, HoneyGlueChangeBoundsPacket.class}, remap = false)
public class HoneyGlueMixin {
    @Inject(method = "handle", at = @At("HEAD"), cancellable = true)
    private void earthwarpbridge$check(PacketContext context, CallbackInfo ci) {
        if (!(context.player() instanceof ServerPlayer player)) {
            return;
        }
        boolean refused = false;
        if ((Object) this instanceof HoneyGlueSpawnPacket spawn) {
            refused = ClaimGuard.refusesGlue(player, AABB.encapsulatingFullBlocks(spawn.from(), spawn.to()));
        } else if ((Object) this instanceof HoneyGlueChangeBoundsPacket change) {
            Entity glue = player.serverLevel().getEntity(change.honeyGlue());
            refused = ClaimGuard.refusesGlue(player, change.bounds()) || glue != null && ClaimGuard.refusesGlue(player, glue.getBoundingBox());
        }
        if (refused) {
            ci.cancel();
        }
    }
}
