package earthwarpbridge;

import io.earthplatform.minecraft.cubic.Cubic;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.util.TriState;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.ICancellableEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.entity.player.PlayerXpEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

/**
 * On servers that ask for it, players without a home explore first: they fly and can't be hurt, but can't build,
 * fight or take anything either. Setting a home puts them in the server's normal game mode.
 *
 * <p>It is adventure mode with creative flight, not creative mode, which would hand out free blocks, and not
 * spectator mode, which would hide players from each other.
 */
final class Explorer {
    private static final String TAG = "earthwarpbridge.exploring";

    static boolean is(Player player) {
        return player instanceof ServerPlayer p && p.getTags().contains(TAG) && p.gameMode.getGameModeForPlayer() == GameType.ADVENTURE;
    }

    /** Starts exploring for anyone without a home. A mode an operator picked for them is left alone. */
    static void tick(MinecraftServer server) {
        if (!server.isDedicatedServer() || !EarthWarpBridge.exploreFirst()) {
            return;
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (EarthWarpBridge.hasHome(player.getUUID())) {
                end(player);
            } else if (is(player)) {
                abilities(player);
            } else if (!player.getTags().contains(TAG) && player.isAlive() && player.level().dimension().equals(Cubic.LEVEL)
                    && player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL) {
                player.addTag(TAG);
                player.stopRiding();
                player.setGameMode(GameType.ADVENTURE);
                abilities(player);
            }
        }
    }

    /** The game takes flight away at each login and respawn. */
    static void abilities(ServerPlayer player) {
        var abilities = player.getAbilities();
        if (abilities.mayfly && abilities.invulnerable) {
            return;
        }
        abilities.mayfly = true;
        abilities.invulnerable = true;
        if (!player.onGround()) {
            abilities.flying = true;
        }
        player.onUpdateAbilities();
    }

    /** Settled: back to the server's normal game mode. Returns whether they had been exploring. */
    static boolean end(ServerPlayer player) {
        boolean exploring = is(player);
        player.removeTag(TAG);
        if (exploring) {
            GameType normal = player.server.getDefaultGameType();
            player.setGameMode(normal);
            player.resetFallDistance();
        }
        return exploring;
    }

    private static void refuse(Player player, ICancellableEvent event) {
        if (is(player)) {
            event.setCanceled(true);
            player.displayClientMessage(Component.literal("You're exploring. Make a home first: /homestead set").withStyle(ChatFormatting.YELLOW), true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onUseBlock(PlayerInteractEvent.RightClickBlock event) {
        refuse(event.getEntity(), event);
        if (event.isCanceled()) {
            event.setCancellationResult(InteractionResult.FAIL);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onUseItem(PlayerInteractEvent.RightClickItem event) {
        refuse(event.getEntity(), event);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onHitBlock(PlayerInteractEvent.LeftClickBlock event) {
        refuse(event.getEntity(), event);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onUseEntity(PlayerInteractEvent.EntityInteract event) {
        refuse(event.getEntity(), event);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onUseEntityPart(PlayerInteractEvent.EntityInteractSpecific event) {
        refuse(event.getEntity(), event);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onAttack(AttackEntityEvent event) {
        refuse(event.getEntity(), event);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onBreak(BlockEvent.BreakEvent event) {
        refuse(event.getPlayer(), event);
    }

    @SubscribeEvent
    public void onPickup(ItemEntityPickupEvent.Pre event) {
        if (is(event.getPlayer())) {
            event.setCanPickup(TriState.FALSE);
        }
    }

    @SubscribeEvent
    public void onPickupXp(PlayerXpEvent.PickupXp event) {
        if (is(event.getEntity())) {
            event.setCanceled(true);
        }
    }
}
