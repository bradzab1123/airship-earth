package earthwarpbridge;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.OwnableEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

/**
 * No fighting between players on a town's land, members included. Open Parties and Claims has a setting for this,
 * but it also covers lone homes, and it judges who may act on the land rather than treating everyone alike.
 *
 * <p>Both ends count, so nobody can shoot out of a town either.
 */
final class SafeTowns {
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onDamage(LivingIncomingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer victim) || !EarthWarpBridge.safeTowns()) {
            return;
        }
        // The one behind it: whoever shot the arrow or lit the TNT, or the owner of the wolf.
        Entity from = event.getSource().getEntity();
        if (from instanceof OwnableEntity pet && pet.getOwner() != null) {
            from = pet.getOwner();
        }
        if (from instanceof ServerPlayer attacker && attacker != victim
                && (Towns.isTownLand(victim) || Towns.isTownLand(attacker))) {
            event.setCanceled(true);
            attacker.displayClientMessage(Component.literal("Towns are safe zones. Players can't be hurt here.").withStyle(ChatFormatting.YELLOW), true);
        }
    }
}
