package earthwarpbridge;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.ryanhcode.sable.Sable;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundGameEventPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A test of weather that differs from place to place. Operators give a player rain with /localweather, and every spot
 * then has the weather of the player nearest to it. It only adds to the world's own weather, so without the command
 * nothing changes. Players see it through the game's own weather packets, so they don't need this mod.
 */
public final class LocalRain {
    /** As fast as the game's own rain starts and stops: five seconds. */
    private static final float FADE = 0.01F;
    /** What Level.isRaining() uses. */
    private static final float RAINING = 0.2F;
    /** As far as the largest view distance. Further away, like in a chunk kept loaded, the world's weather applies. */
    private static final double REACH_SQ = 512.0 * 512.0;
    private static final Map<UUID, Sky> SKIES = new ConcurrentHashMap<>();

    private static final class Sky {
        boolean rain;
        boolean thunder;
        volatile float rainLevel;
        float thunderLevel;
        float sentRain = -1;
        float sentThunder = -1;
    }

    /** Whether local rain falls anywhere. Only a quick first check: ask at() about a place. */
    public static boolean anywhere(Level level) {
        return level instanceof ServerLevel && !SKIES.isEmpty();
    }

    /** Whether local rain falls around this block. Shelter and the biome are checked by the caller. */
    public static boolean at(Level level, BlockPos pos) {
        if (!anywhere(level)) {
            return false;
        }
        // A ship's blocks are stored far from where the ship is.
        Vec3 spot = Sable.HELPER.projectOutOfSubLevel(level, Vec3.atCenterOf(pos));
        ServerPlayer nearest = null;
        double best = REACH_SQ;
        for (ServerPlayer player : ((ServerLevel) level).players()) {
            double dx = player.getX() - spot.x;
            double dz = player.getZ() - spot.z;
            double distance = dx * dx + dz * dz;
            if (distance < best && !player.isSpectator()) {
                best = distance;
                nearest = player;
            }
        }
        Sky sky = nearest == null ? null : SKIES.get(nearest.getUUID());
        return sky != null && sky.rainLevel > RAINING;
    }

    @SubscribeEvent
    public void onServerTick(ServerTickEvent.Post event) {
        if (SKIES.isEmpty()) {
            return;
        }
        MinecraftServer server = event.getServer();
        // The game doesn't tell a player who changes dimension or respawns about local rain, so repeat it every second.
        boolean repeat = server.getTickCount() % 20 == 0;
        SKIES.entrySet().removeIf(entry -> {
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null) {
                return true;
            }
            Sky sky = entry.getValue();
            sky.rainLevel = fade(sky.rainLevel, sky.rain);
            sky.thunderLevel = fade(sky.thunderLevel, sky.thunder);
            show(player, sky, repeat);
            return !sky.rain && sky.rainLevel == 0 && sky.thunderLevel == 0;
        });
    }

    private static float fade(float level, boolean on) {
        return Math.clamp(level + (on ? FADE : -FADE), 0.0F, 1.0F);
    }

    private static void show(ServerPlayer player, Sky sky, boolean repeat) {
        ServerLevel level = player.serverLevel();
        if (!level.dimensionType().hasSkyLight() || level.dimensionType().hasCeiling()) {
            return;
        }
        // While the world's own weather changes, the game sends everyone its level each tick, which undoes ours.
        boolean undone = level.getRainLevel(0) != level.getRainLevel(1) || level.getThunderLevel(0) != level.getThunderLevel(1);
        float rain = Math.max(sky.rainLevel, level.getRainLevel(1));
        float thunder = Math.max(sky.thunderLevel, level.getThunderLevel(1));
        if (repeat || undone || rain != sky.sentRain || thunder != sky.sentThunder) {
            player.connection.send(new ClientboundGameEventPacket(ClientboundGameEventPacket.RAIN_LEVEL_CHANGE, rain));
            player.connection.send(new ClientboundGameEventPacket(ClientboundGameEventPacket.THUNDER_LEVEL_CHANGE, thunder));
            sky.sentRain = rain;
            sky.sentThunder = thunder;
        }
    }

    @SubscribeEvent
    public void onServerStopping(ServerStoppingEvent event) {
        SKIES.clear();
    }

    @SubscribeEvent
    public void onRegisterCommands(RegisterCommandsEvent event) {
        CommandDispatcher<CommandSourceStack> dispatcher = event.getDispatcher();
        dispatcher.register(Commands.literal("localweather").requires(source -> source.hasPermission(2))
                .then(choice("rain", true, false))
                .then(choice("thunder", true, true))
                .then(choice("off", false, false))
                .then(Commands.literal("check").executes(context -> check(context.getSource()))));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> choice(String name, boolean rain, boolean thunder) {
        return Commands.literal(name)
                .executes(context -> set(context.getSource(), List.of(context.getSource().getPlayerOrException()), name, rain, thunder))
                .then(Commands.argument("players", EntityArgument.players())
                        .executes(context -> set(context.getSource(), EntityArgument.getPlayers(context, "players"), name, rain, thunder)));
    }

    private static int set(CommandSourceStack source, Collection<ServerPlayer> players, String name, boolean rain, boolean thunder) {
        for (ServerPlayer player : players) {
            Sky sky = rain ? SKIES.computeIfAbsent(player.getUUID(), id -> new Sky()) : SKIES.get(player.getUUID());
            if (sky != null) {
                sky.rain = rain;
                sky.thunder = thunder;
            }
            source.sendSuccess(() -> Component.literal("Local weather for ").append(player.getDisplayName()).append(": " + name)
                    .withStyle(ChatFormatting.AQUA), true);
        }
        return players.size();
    }

    /** Says what the server thinks, to compare with what the player sees. */
    private static int check(CommandSourceStack source) {
        ServerLevel level = source.getLevel();
        BlockPos pos = BlockPos.containing(source.getPosition());
        String text = String.format("Local rain here: %s. Rain lands on this block: %s. World's own rain: %s.",
                yes(at(level, pos)), yes(level.isRainingAt(pos)), yes(level.isRaining()));
        source.sendSuccess(() -> Component.literal(text).withStyle(ChatFormatting.AQUA), false);
        return 1;
    }

    private static String yes(boolean value) {
        return value ? "yes" : "no";
    }
}
