package earthwarpbridge;

import com.mapter.aeroclaims.claim.Claim;
import com.mapter.aeroclaims.claim.ClaimManager;
import com.simibubi.create.content.contraptions.AssemblyException;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper.AssemblyTransform;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.neoforged.fml.ModList;
import xaero.pac.common.server.api.OpenPACServerAPI;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Closes the ways an airship could take blocks from, or put blocks on, claimed land. Open Parties
 * and Claims checks players and Create's machines, but knows nothing of Aeronautics' own.
 * The mixins in earthwarpbridge.mixin call this. Everything is allowed when the claims mod is absent.
 */
public final class ClaimGuard {
    private static final boolean SHIP_CLAIMS = ModList.get().isLoaded("aeroclaims");

    /** Whose hand is on a Physics Assembler's lever during the current packet. Server thread only. */
    private static UUID pulling;
    /** The ship a Physics Assembler is about to put down, and for whom. Server thread only. */
    private static SubLevel unpacking;
    private static UUID unpackingFor;

    private ClaimGuard() {}

    // ---- Physics Assembler ----

    /** Called for every lever pull. Returns true when it must not happen. */
    public static boolean refusesLever(ServerPlayer player, BlockPos assembler) {
        pulling = null;
        if (!EarthWarpBridge.TOWNS) {
            return false;
        }
        // A lever on a ship is judged by where the ship would unpack, in checkUnpack.
        if (Sable.HELPER.getContaining(player.serverLevel(), assembler) == null && !mayBuild(player, assembler)) {
            tell(player, "You can't launch ships from land claimed by someone else.");
            return true;
        }
        pulling = player.getUUID();
        return false;
    }

    /** Hands over who is pulling, once. Null for a Deployer or anything else that isn't a player. */
    public static UUID takePuller() {
        UUID by = pulling;
        pulling = null;
        return by;
    }

    /** Stops an assembler outside a claim from lifting blocks out of it. */
    public static void checkLift(Level level, BlockPos assembler, Collection<BlockPos> blocks) throws AssemblyException {
        if (!EarthWarpBridge.TOWNS || !(level instanceof ServerLevel server)) {
            return;
        }
        ChunkPos from = new ChunkPos(assembler);
        Set<ChunkPos> chunks = new HashSet<>();
        for (BlockPos pos : blocks) {
            ChunkPos to = new ChunkPos(pos);
            if (chunks.add(to) && machineBlocked(server, to, from)) {
                throw new AssemblyException(Component.literal("Part of this is on land claimed by someone else."));
            }
        }
    }

    /** Stops a ship from being unpacked onto a claim by someone who may not build there. */
    public static void checkUnpack(Level level, SubLevel ship, UUID by) throws AssemblyException {
        if (!EarthWarpBridge.TOWNS || !(level instanceof ServerLevel server)) {
            return;
        }
        var box = ship.boundingBox();
        // One block of slack, because unpacking lines the ship up with the grid first.
        int minX = (int) Math.floor(box.minX() - 1) >> 4;
        int maxX = (int) Math.floor(box.maxX() + 1) >> 4;
        int minZ = (int) Math.floor(box.minZ() - 1) >> 4;
        int maxZ = (int) Math.floor(box.maxZ() + 1) >> 4;
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                if (claimed(server, x, z) && (by == null || !mayBuild(server, by, x, z))) {
                    throw new AssemblyException(Component.literal("Too close to land claimed by someone else to unpack here."));
                }
            }
        }
    }

    /** Called just before a Physics Assembler puts its ship down, so refusesUnpack knows who for. */
    public static void unpacking(SubLevel ship, UUID by) {
        unpacking = ship;
        unpackingFor = by;
    }

    /**
     * The last check before blocks land, for everything that unpacks: assemblers, Swivel Bearings and merging glue.
     * It looks at where each block will really go, arms of Create contraptions included.
     */
    public static boolean refusesUnpack(Level level, SubLevel ship, BlockPos goal, AssemblyTransform transform, Collection<BlockPos> blocks) {
        boolean assembler = unpacking == ship;
        UUID by = unpackingFor;
        unpacking = null;
        unpackingFor = null;
        if (!EarthWarpBridge.TOWNS || !(level instanceof ServerLevel server)) {
            return false;
        }
        ChunkPos from = new ChunkPos(goal);
        Set<ChunkPos> chunks = new HashSet<>();
        for (BlockPos pos : blocks) {
            ChunkPos to = new ChunkPos(transform.apply(pos));
            if (!chunks.add(to) || !claimed(server, to.x, to.z)) {
                continue;
            }
            if (assembler ? by == null || !mayBuild(server, by, to.x, to.z) : machineBlocked(server, to, from)) {
                ServerPlayer player = by == null ? null : server.getServer().getPlayerList().getPlayer(by);
                if (player != null) {
                    tell(player, "Part of the ship would land on someone else's claim.");
                }
                return true;
            }
        }
        return false;
    }

    // ---- other machines ----

    /** Borehead drills. One on a ship never digs claimed land, not even its owner's: the ship could be anyone's. */
    public static boolean refusesDrill(Level level, BlockPos target, BlockPos drill) {
        if (!EarthWarpBridge.TOWNS || !(level instanceof ServerLevel server)) {
            return false;
        }
        if (Sable.HELPER.getContaining(level, target) != null) {
            return SHIP_CLAIMS && ShipClaims.active(server, target);
        }
        // Without a position, or aboard a ship, the drill counts as coming from unclaimed land.
        ChunkPos to = new ChunkPos(target);
        return claimed(server, to.x, to.z)
                && (drill == null || Sable.HELPER.getContaining(level, drill) != null || machineBlocked(server, to, new ChunkPos(drill)));
    }

    /** Leaves, ice, melons, TNT and beehives on claimed land do not react when a ship hits them. */
    public static boolean refusesShatter(ServerLevel level, BlockPos pos) {
        return EarthWarpBridge.TOWNS && claimed(level, pos.getX() >> 4, pos.getZ() >> 4);
    }

    /** Springs are placed by their own packet, which skips the usual block placing checks. */
    public static boolean refusesPlacing(ServerPlayer player, BlockPos a, BlockPos b) {
        if (!EarthWarpBridge.TOWNS || (mayBuild(player, a) && mayBuild(player, b))) {
            return false;
        }
        tell(player, "This land is claimed by someone else.");
        return true;
    }

    /** Controls, ropes and name plates that players work through the airship mods' own packets. */
    public static boolean refusesTouch(ServerPlayer player, BlockPos... at) {
        if (!EarthWarpBridge.TOWNS) {
            return false;
        }
        for (BlockPos pos : at) {
            if (pos != null && (!mayBuild(player, pos) || SHIP_CLAIMS && !ShipClaims.mayUse(player, pos))) {
                tell(player, "This belongs to someone else.");
                return true;
            }
        }
        return false;
    }

    /** Honey glue covers a box, so every chunk under it counts. */
    public static boolean refusesGlue(ServerPlayer player, AABB box) {
        if (!EarthWarpBridge.TOWNS) {
            return false;
        }
        int minX = (int) Math.floor(box.minX) >> 4;
        int maxX = (int) Math.floor(box.maxX) >> 4;
        int minZ = (int) Math.floor(box.minZ) >> 4;
        int maxZ = (int) Math.floor(box.maxZ) >> 4;
        // The box comes from the player's own game, so don't let a huge one stall the server.
        boolean refused = (long) maxX - minX > 32 || (long) maxZ - minZ > 32;
        for (int x = minX; !refused && x <= maxX; x++) {
            for (int z = minZ; !refused && z <= maxZ; z++) {
                refused = !mayBuild(player, new BlockPos(x << 4, 0, z << 4));
            }
        }
        if (refused) {
            tell(player, "This land is claimed by someone else.");
        }
        return refused;
    }

    // ---- Open Parties and Claims ----

    private static boolean claimed(ServerLevel level, int chunkX, int chunkZ) {
        return OpenPACServerAPI.get(level.getServer()).getServerClaimsManager().get(level.dimension().location(), chunkX, chunkZ) != null;
    }

    private static boolean mayBuild(ServerPlayer player, BlockPos pos) {
        int x = pos.getX() >> 4;
        int z = pos.getZ() >> 4;
        ServerLevel level = player.serverLevel();
        return !claimed(level, x, z)
                || OpenPACServerAPI.get(level.getServer()).getChunkProtection().hasChunkAccess(player, level.dimension().location(), x, z);
    }

    private static boolean mayBuild(ServerLevel level, UUID player, int chunkX, int chunkZ) {
        ServerPlayer online = level.getServer().getPlayerList().getPlayer(player);
        var protection = OpenPACServerAPI.get(level.getServer()).getChunkProtection();
        // By player when possible, because that also honours an admin's bypass mode.
        return online != null
                ? protection.hasChunkAccess(online, level.dimension().location(), chunkX, chunkZ)
                : protection.hasChunkAccess(player, level.dimension().location(), chunkX, chunkZ);
    }

    /** The claims mod's own rule for a machine in one chunk changing blocks in another. */
    private static boolean machineBlocked(ServerLevel level, ChunkPos to, ChunkPos from) {
        return OpenPACServerAPI.get(level.getServer()).getChunkProtection().onPosAffectedByAnotherPos(level, to, level, from, false, true, false);
    }

    private static void tell(ServerPlayer player, String text) {
        player.displayClientMessage(Component.literal(text).withStyle(ChatFormatting.RED), true);
    }

    /** Apart, so its classes load only when the ship claims mod is there. */
    private static final class ShipClaims {
        static boolean active(ServerLevel level, BlockPos pos) {
            Claim claim = ClaimManager.getClaimAt(level, pos);
            return claim != null && claim.isActive();
        }

        static boolean mayUse(ServerPlayer player, BlockPos pos) {
            Claim claim = ClaimManager.getClaimAt(player.serverLevel(), pos);
            return claim == null || !claim.isActive() || ClaimManager.getPermissionResolver().canAccess(player, claim);
        }
    }
}
