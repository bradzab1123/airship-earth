package earthwarpbridge;

import com.mapter.aeroclaims.claim.Claim;
import com.mapter.aeroclaims.claim.ClaimSavedData;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.fml.ModList;
import xaero.pac.common.parties.party.member.api.IPartyMemberAPI;
import xaero.pac.common.server.api.OpenPACServerAPI;
import xaero.pac.common.server.config.ServerConfig;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ends the protection of ships whose owner has been away as long as Open Parties and Claims lets land stand
 * (playerClaimsExpirationTime). That mod releases the land itself; Aeronautics Claims has no time limit of its own.
 * Time only counts while the server runs, like the land's, so an outage never costs anyone a ship.
 */
final class Decay {
    private static final long CHECK_MS = 60_000L;
    private static final int SAVE_EVERY = 10; // checks
    private static final boolean SHIP_CLAIMS = ModList.get().isLoaded("aeroclaims");
    private static final String UPTIME = "uptime";
    private static final Map<UUID, Long> LAST_SEEN = new ConcurrentHashMap<>();
    private static long uptime;
    private static long lastCheck;
    private static int checks;
    private static boolean unreadable;

    private Decay() {
    }

    static long limitHours() {
        return ServerConfig.CONFIG.playerClaimsExpirationTime.get();
    }

    /** For messages: "14 days", or hours when it doesn't come out even. */
    static String limitText() {
        long hours = limitHours();
        return hours % 24 == 0 ? hours / 24 + (hours == 24 ? " day" : " days") : hours + " hours";
    }

    static void load(MinecraftServer server) {
        LAST_SEEN.clear();
        uptime = 0L;
        checks = 0;
        unreadable = false;
        lastCheck = System.nanoTime();
        Path file = file(server);
        if (!Files.exists(file)) {
            return;
        }
        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(file)) {
            props.load(in);
            uptime = Long.parseLong(props.getProperty(UPTIME, "0"));
            for (String key : props.stringPropertyNames()) {
                if (!key.equals(UPTIME)) {
                    LAST_SEEN.put(UUID.fromString(key), Long.parseLong(props.getProperty(key)));
                }
            }
        } catch (IOException | RuntimeException e) {
            // Everyone counts as seen just now, so a damaged file can only make protection last longer.
            LAST_SEEN.clear();
            unreadable = true;
            EarthWarpBridge.LOGGER.error("Could not read {}. Ship protection won't expire until it is fixed or deleted.", file, e);
        }
    }

    static void save(MinecraftServer server) {
        if (unreadable) {
            return;
        }
        Properties props = new Properties();
        props.setProperty(UPTIME, String.valueOf(uptime));
        LAST_SEEN.forEach((id, seen) -> props.setProperty(id.toString(), String.valueOf(seen)));
        Path file = file(server);
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        try {
            try (OutputStream out = Files.newOutputStream(tmp)) {
                props.store(out, "Earth Warp Bridge: when players were last on, in milliseconds of server running time");
            }
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            EarthWarpBridge.LOGGER.warn("Failed to save {}: {}", file, e.toString());
        }
    }

    private static Path file(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).resolve("earth_last_seen.properties");
    }

    static void seen(ServerPlayer player) {
        LAST_SEEN.put(player.getUUID(), uptime);
    }

    static void tick(MinecraftServer server) {
        long now = System.nanoTime();
        long passed = (now - lastCheck) / 1_000_000L;
        if (passed < CHECK_MS) {
            return;
        }
        lastCheck = now;
        check(server, passed);
        if (++checks % SAVE_EVERY == 0) {
            save(server);
        }
    }

    private static void check(MinecraftServer server, long passed) {
        uptime += passed;
        server.getPlayerList().getPlayers().forEach(Decay::seen);
        if (SHIP_CLAIMS && !unreadable) {
            Ships.expire(server);
        }
    }

    /** Whether this player and everyone in their party have been away too long. Someone never seen starts now. */
    private static boolean abandoned(MinecraftServer server, UUID owner) {
        long limit = limitHours() * 3_600_000L;
        if (uptime - LAST_SEEN.computeIfAbsent(owner, k -> uptime) < limit) {
            return false;
        }
        var party = OpenPACServerAPI.get(server).getPartyManager().getPartyByMember(owner);
        return party == null || party.getMemberInfoStream().map(IPartyMemberAPI::getUUID)
                .noneMatch(id -> uptime - LAST_SEEN.computeIfAbsent(id, k -> uptime) < limit);
    }

    /** Apart, so its classes only load with Aeronautics Claims installed. */
    private static final class Ships {
        static void expire(MinecraftServer server) {
            for (ServerLevel level : server.getAllLevels()) {
                ClaimSavedData data = ClaimSavedData.get(level);
                for (Claim claim : List.copyOf(data.getClaims())) {
                    if (claim.isActive() && claim.getOwner() != null && abandoned(server, claim.getOwner())) {
                        claim.setActive(false);
                        data.setDirty();
                        EarthWarpBridge.LOGGER.info("Ended the protection of a ship at {}: owner {} has been away for {}.",
                                claim.getCenter(), claim.getOwner(), limitText());
                    }
                }
            }
        }
    }
}
