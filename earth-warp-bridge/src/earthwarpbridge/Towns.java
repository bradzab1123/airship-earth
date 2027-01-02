package earthwarpbridge;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import io.earthplatform.geography.GeoPoint;
import io.earthplatform.minecraft.cubic.Cubic;
import io.earthplatform.minecraft.cubic.earth.EarthGenerator;
import io.earthplatform.minecraft.cubic.play.EarthTowns;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.storage.LevelResource;
import xaero.pac.common.claims.player.api.IPlayerChunkClaimAPI;
import xaero.pac.common.claims.result.api.AreaClaimResult;
import xaero.pac.common.claims.result.api.ClaimResult;
import xaero.pac.common.parties.party.member.PartyMemberRank;
import xaero.pac.common.parties.party.member.api.IPartyMemberAPI;
import xaero.pac.common.server.api.OpenPACServerAPI;
import xaero.pac.common.server.config.ServerConfig;
import xaero.pac.common.server.parties.party.api.IPartyManagerAPI;
import xaero.pac.common.server.parties.party.api.IServerPartyAPI;
import xaero.pac.common.server.player.config.api.v2.IPlayerConfigAPI;
import xaero.pac.common.server.player.config.PlayerConfig;
import xaero.pac.common.server.player.config.api.v2.PlayerConfigOptions;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Towns: a name and a place on Earth for an Open Parties and Claims party.
 *
 * The party is the security boundary. Land claims and ship claims both trust party members, so a
 * stranger who joins an open town is only a "newcomer" recorded here. They get no access to
 * anything until town staff run /town trust, which adds them to the party.
 *
 * Only touch this class when Open Parties and Claims is installed (EarthWarpBridge.TOWNS).
 */
final class Towns {
    /** Latin letters only, accents included, so nobody can copy a town's name with lookalike letters. */
    private static final Pattern NAME = Pattern.compile("[L0-9][L0-9 '\\-]{1,22}[L0-9]".replace("L", "A-Za-z\\u00C0-\\u00D6\\u00D8-\\u00F6\\u00F8-\\u017E"));
    private static final int MAX_CLAIM_RADIUS = 5; // chunks; Open Parties and Claims' own reach
    private static final int PAGE = 8;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private static final List<Town> TOWNS = new ArrayList<>();
    private static Path file;
    /** Set when the file could not be read, so a later save can't replace it with an empty list. */
    private static boolean readFailed;

    private Towns() {}

    static final class Town {
        UUID party;
        /** The party's owner when last seen. Land is held in the owner's name, so it has to follow a transfer. */
        UUID mayor;
        String name;
        String place;
        int x;
        int y;
        int z;
        boolean open;
        boolean listed;
        Map<UUID, String> newcomers = new LinkedHashMap<>();

        BlockPos pos() {
            return new BlockPos(x, y, z);
        }
    }

    // ---- storage ----

    static void load(MinecraftServer server) {
        file = server.getWorldPath(LevelResource.ROOT).resolve("earth_towns.json");
        TOWNS.clear();
        readFailed = false;
        if (!Files.exists(file)) {
            return;
        }
        try {
            Town[] read = GSON.fromJson(Files.readString(file), Town[].class);
            for (Town t : read == null ? new Town[0] : read) {
                if (t == null || t.party == null || t.name == null) {
                    throw new IOException("a town without a party or a name");
                }
                if (t.newcomers == null) {
                    t.newcomers = new LinkedHashMap<>();
                }
                TOWNS.add(t);
            }
            EarthWarpBridge.LOGGER.info("Loaded {} town(s)", TOWNS.size());
        } catch (IOException | RuntimeException e) {
            readFailed = true;
            TOWNS.clear();
            EarthWarpBridge.LOGGER.error("Could not read {}. Towns are off until it is fixed; the file is left alone.", file, e);
        }
    }

    private static void save() {
        if (file == null || readFailed) {
            return;
        }
        // Write beside it, then swap, so a crash can't leave half a file.
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        try {
            Files.writeString(tmp, GSON.toJson(TOWNS));
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            EarthWarpBridge.LOGGER.error("Could not save towns to {}", file, e);
        }
    }

    /** Every few seconds: follow changes made through the claims mod's own commands. */
    static void tend(MinecraftServer server) {
        boolean changed = false;
        for (Town town : TOWNS) {
            IServerPartyAPI party = party(server, town);
            if (party == null) {
                continue;
            }
            changed |= followMayor(server, town, party);
            // Someone who joined a party by invitation is no longer a newcomer anywhere.
            changed |= town.newcomers.keySet().removeIf(id -> parties(server).getPartyByMember(id) != null);
            for (Map.Entry<UUID, String> e : town.newcomers.entrySet()) {
                ServerPlayer online = server.getPlayerList().getPlayer(e.getKey());
                if (online != null && !online.getGameProfile().getName().equals(e.getValue())) {
                    e.setValue(online.getGameProfile().getName());
                    changed = true;
                }
            }
        }
        if (changed) {
            save();
        }
    }

    /**
     * After /oparties transfer, moves the town's land to the new owner. The claims mod leaves it with the old one,
     * which would give the town a second land allowance and stop the new mayor from releasing any of it.
     */
    private static boolean followMayor(MinecraftServer server, Town town, IServerPartyAPI party) {
        UUID now = party.getOwner().getUUID();
        UUID before = town.mayor;
        if (now.equals(before)) {
            return false;
        }
        town.mayor = now;
        if (before != null) {
            var claims = OpenPACServerAPI.get(server).getServerClaimsManager();
            for (ServerLevel level : server.getAllLevels()) {
                var dim = level.dimension().location();
                var held = claims.getPlayerInfo(before).getDimension(dim);
                if (held != null) {
                    List<ChunkPos> chunks = held.getStream().flatMap(l -> l.getStream()).toList();
                    chunks.forEach(c -> claims.claim(dim, now, -1, c.x, c.z, false));
                }
            }
            applyName(server, party, town.name);
        }
        return true;
    }

    // ---- lookups ----

    private static IPartyManagerAPI parties(MinecraftServer server) {
        return OpenPACServerAPI.get(server).getPartyManager();
    }

    private static IServerPartyAPI party(MinecraftServer server, Town town) {
        return parties(server).getPartyById(town.party);
    }

    /** Towns whose party still exists. A disbanded or expired party hides its town. */
    private static Stream<Town> live(MinecraftServer server) {
        return TOWNS.stream().filter(t -> party(server, t) != null);
    }

    private static Town byName(MinecraftServer server, String name) {
        return live(server).filter(t -> t.name.equalsIgnoreCase(name.trim())).findFirst().orElse(null);
    }

    private static Town byParty(UUID party) {
        return TOWNS.stream().filter(t -> t.party.equals(party)).findFirst().orElse(null);
    }

    /** The town a player belongs to, as a party member or as a newcomer. */
    private static Town townOf(MinecraftServer server, UUID player) {
        IServerPartyAPI party = parties(server).getPartyByMember(player);
        if (party != null) {
            return byParty(party.getId());
        }
        return live(server).filter(t -> t.newcomers.containsKey(player)).findFirst().orElse(null);
    }

    enum Standing { NONE, NEWCOMER, ALONE, TOGETHER }

    /** How far this player has got with town life, for the guide. */
    static Standing standing(MinecraftServer server, UUID player) {
        IServerPartyAPI party = parties(server).getPartyByMember(player);
        if (party == null) {
            return townOf(server, player) == null ? Standing.NONE : Standing.NEWCOMER;
        }
        if (byParty(party.getId()) == null && party.getOwner().getUUID().equals(player)) {
            return Standing.NONE; // a party, but no town yet
        }
        return party.getMemberCount() > 1 ? Standing.TOGETHER : Standing.ALONE;
    }

    static boolean isProtected(MinecraftServer server, BlockPos pos) {
        return OpenPACServerAPI.get(server).getServerClaimsManager().get(Cubic.LEVEL.location(), pos) != null;
    }

    /**
     * Claims the 3x3 chunks around a home that isn't protected yet. Members of someone else's party don't get land
     * of their own: the town claims for them. Returns whether it claimed the home.
     */
    static boolean protectHome(ServerPlayer player, BlockPos home) {
        MinecraftServer server = player.server;
        UUID id = player.getUUID();
        IServerPartyAPI party = parties(server).getPartyByMember(id);
        if (isProtected(server, home) || party != null && !party.getOwner().getUUID().equals(id)
                || !OpenPACServerAPI.get(server).getPlayerConfigManager().getLoadedConfig(id).getEffective(PlayerConfigOptions.ALLOWED_TO_CLAIM)) {
            return false;
        }
        claimAround(server, id, home);
        return isProtected(server, home);
    }

    /** The chunk, then its neighbours, skipping what is taken. */
    private static void claimAround(MinecraftServer server, UUID id, BlockPos home) {
        var claims = OpenPACServerAPI.get(server).getServerClaimsManager();
        var dim = Cubic.LEVEL.location();
        ChunkPos at = new ChunkPos(home);
        // The home's own chunk first, so a full allowance or a close neighbour can only cost the edges.
        for (int ring = 0; ring <= 1; ring++) {
            for (int x = at.x - ring; x <= at.x + ring; x++) {
                for (int z = at.z - ring; z <= at.z + ring; z++) {
                    if (claims.get(dim, x, z) == null) {
                        claims.tryToClaim(dim, id, -1, dim, at.x, at.z, x, z, false);
                    }
                }
            }
        }
    }

    private static final int ARRIVAL_RADIUS = 2; // chunks

    /** Makes the free land around the arrival spot a server claim, which only operators can build on. */
    static void keepFree(MinecraftServer server, BlockPos pos) {
        var claims = OpenPACServerAPI.get(server).getServerClaimsManager();
        var dim = Cubic.LEVEL.location();
        ChunkPos at = new ChunkPos(pos);
        for (int x = at.x - ARRIVAL_RADIUS; x <= at.x + ARRIVAL_RADIUS; x++) {
            for (int z = at.z - ARRIVAL_RADIUS; z <= at.z + ARRIVAL_RADIUS; z++) {
                if (claims.get(dim, x, z) == null) {
                    claims.claim(dim, PlayerConfig.SERVER_CLAIM_UUID, -1, x, z, false);
                }
            }
        }
    }

    static boolean isServerLand(MinecraftServer server, BlockPos pos) {
        IPlayerChunkClaimAPI claim = OpenPACServerAPI.get(server).getServerClaimsManager().get(Cubic.LEVEL.location(), pos);
        return claim != null && claim.getPlayerId().equals(PlayerConfig.SERVER_CLAIM_UUID);
    }

    /** Whether this player stands on a town's land, which is held in its mayor's name, in any dimension. */
    static boolean isTownLand(ServerPlayer player) {
        MinecraftServer server = player.server;
        IPlayerChunkClaimAPI claim = OpenPACServerAPI.get(server).getServerClaimsManager().get(player.level().dimension().location(), player.blockPosition());
        if (claim == null) {
            return false;
        }
        IServerPartyAPI party = parties(server).getPartyByMember(claim.getPlayerId());
        return party != null && party.getOwner().getUUID().equals(claim.getPlayerId()) && byParty(party.getId()) != null;
    }

    static boolean inParty(MinecraftServer server, UUID player) {
        return parties(server).getPartyByMember(player) != null;
    }

    /** Frees the land that came with a home, unless it is part of a town now. */
    static void releaseHome(MinecraftServer server, UUID player, BlockPos home) {
        if (parties(server).getPartyByMember(player) != null) {
            return;
        }
        var claims = OpenPACServerAPI.get(server).getServerClaimsManager();
        var dim = Cubic.LEVEL.location();
        ChunkPos at = new ChunkPos(home);
        for (int x = at.x - 1; x <= at.x + 1; x++) {
            for (int z = at.z - 1; z <= at.z + 1; z++) {
                IPlayerChunkClaimAPI claim = claims.get(dim, x, z);
                if (claim != null && claim.getPlayerId().equals(player)) {
                    claims.unclaim(dim, x, z);
                }
            }
        }
    }

    /** A town this player may travel to: any listed one, or their own. */
    static Town reachable(MinecraftServer server, UUID player, String name) {
        Town town = byName(server, name);
        return town != null && (town.listed || town == townOf(server, player)) ? town : null;
    }

    static SuggestionProvider<CommandSourceStack> suggestReachable() {
        return (ctx, builder) -> {
            ServerPlayer player = ctx.getSource().getPlayer();
            MinecraftServer server = ctx.getSource().getServer();
            Town own = player == null ? null : townOf(server, player.getUUID());
            return SharedSuggestionProvider.suggest(live(server).filter(t -> t.listed || t == own).map(t -> t.name), builder);
        };
    }

    /** False when the spot is on land claimed by someone whose party this player isn't in. */
    static boolean maySettle(MinecraftServer server, UUID player, BlockPos pos) {
        IPlayerChunkClaimAPI claim = OpenPACServerAPI.get(server).getServerClaimsManager().get(Cubic.LEVEL.location(), pos);
        if (claim == null || claim.getPlayerId().equals(player)) {
            return true;
        }
        IServerPartyAPI owner = parties(server).getPartyByMember(claim.getPlayerId());
        if (owner == null) {
            return false;
        }
        // Newcomers don't count: a home or a town inside the walls would outlast their stay.
        return owner.getMemberInfo(player) != null;
    }

    // ---- commands ----

    @FunctionalInterface
    private interface TownAction {
        int run(ServerPlayer player, Town town, IServerPartyAPI party) throws CommandSyntaxException;
    }

    static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("town")
                // The console may use /town delete; the rest answers that it needs a player.
                .requires(src -> src.getEntity() instanceof ServerPlayer || src.hasPermission(2))
                .executes(ctx -> help(ctx.getSource()))
                .then(Commands.literal("help").executes(ctx -> help(ctx.getSource())))
                .then(Commands.literal("create").then(Commands.argument("name", StringArgumentType.greedyString())
                        .executes(ctx -> create(ctx.getSource().getPlayerOrException(), StringArgumentType.getString(ctx, "name")))))
                .then(Commands.literal("list")
                        .executes(ctx -> list(ctx.getSource().getPlayerOrException(), 1))
                        .then(Commands.argument("page", IntegerArgumentType.integer(1))
                                .executes(ctx -> list(ctx.getSource().getPlayerOrException(), IntegerArgumentType.getInteger(ctx, "page")))))
                .then(Commands.literal("info")
                        .executes(ctx -> info(ctx, null))
                        .then(Commands.argument("town", StringArgumentType.greedyString()).suggests(suggestReachable())
                                .executes(ctx -> info(ctx, StringArgumentType.getString(ctx, "town")))))
                .then(Commands.literal("join").then(Commands.argument("town", StringArgumentType.greedyString()).suggests(suggestReachable())
                        .executes(ctx -> join(ctx.getSource().getPlayerOrException(), StringArgumentType.getString(ctx, "town")))))
                .then(Commands.literal("leave").executes(ctx -> leave(ctx.getSource().getPlayerOrException())))
                .then(Commands.literal("trust").then(Commands.argument("player", StringArgumentType.word()).suggests(newcomers())
                        .executes(ctx -> staff(ctx, PartyMemberRank.MODERATOR, (p, t, party) -> trust(p, t, party, StringArgumentType.getString(ctx, "player"))))))
                .then(Commands.literal("remove").then(Commands.argument("player", StringArgumentType.word()).suggests(newcomers())
                        .executes(ctx -> staff(ctx, PartyMemberRank.MODERATOR, (p, t, party) -> remove(p, t, StringArgumentType.getString(ctx, "player"))))))
                .then(Commands.literal("claim")
                        .executes(ctx -> claim(ctx, 0, true))
                        .then(Commands.argument("radius", IntegerArgumentType.integer(0, MAX_CLAIM_RADIUS))
                                .executes(ctx -> claim(ctx, IntegerArgumentType.getInteger(ctx, "radius"), true))))
                .then(Commands.literal("unclaim")
                        .executes(ctx -> claim(ctx, 0, false))
                        .then(Commands.argument("radius", IntegerArgumentType.integer(0, MAX_CLAIM_RADIUS))
                                .executes(ctx -> claim(ctx, IntegerArgumentType.getInteger(ctx, "radius"), false))))
                .then(Commands.literal("open").executes(ctx -> staff(ctx, PartyMemberRank.ADMIN, (p, t, party) ->
                        set(p, t, x -> x.open = true, "Anyone can now join as a newcomer. They can't build until you run /town trust <player>."))))
                .then(Commands.literal("close").executes(ctx -> staff(ctx, PartyMemberRank.ADMIN, (p, t, party) ->
                        set(p, t, x -> x.open = false, "Joining is now by invitation only."))))
                .then(Commands.literal("show").executes(ctx -> staff(ctx, PartyMemberRank.ADMIN, (p, t, party) ->
                        set(p, t, x -> x.listed = true, "Your town is on /town list. Anyone can see where it is and set a warp course to it."))))
                .then(Commands.literal("hide").executes(ctx -> staff(ctx, PartyMemberRank.ADMIN, (p, t, party) ->
                        set(p, t, x -> x.listed = false, "Your town is off /town list."))))
                .then(Commands.literal("move").executes(ctx -> staff(ctx, PartyMemberRank.ADMIN, Towns::move)))
                .then(Commands.literal("rename").then(Commands.argument("name", StringArgumentType.greedyString())
                        .executes(ctx -> staff(ctx, PartyMemberRank.ADMIN, (p, t, party) -> rename(p, t, party, StringArgumentType.getString(ctx, "name"))))))
                .then(Commands.literal("delete").requires(src -> src.hasPermission(2))
                        .then(Commands.argument("town", StringArgumentType.greedyString())
                                .suggests((ctx, b) -> SharedSuggestionProvider.suggest(live(ctx.getSource().getServer()).map(t -> t.name), b))
                                .executes(ctx -> delete(ctx.getSource(), StringArgumentType.getString(ctx, "town"))))));
    }

    private static int help(CommandSourceStack source) {
        line(source, "=== Towns ===", ChatFormatting.GOLD);
        line(source, "/town create <name>: found a town where you stand and claim the land around it", ChatFormatting.GRAY);
        line(source, "/town claim [radius], /town unclaim [radius]: protect more land, in chunks", ChatFormatting.GRAY);
        line(source, "/town list, /town info [town], /town join <town>, /town leave", ChatFormatting.GRAY);
        line(source, "/oparties member invite <player>: invite a friend, who can build at once", ChatFormatting.GRAY);
        line(source, "/town open or close: let strangers join. /town trust <player> lets one build", ChatFormatting.GRAY);
        line(source, "/town show or hide: put the town on the public list, or take it off", ChatFormatting.GRAY);
        line(source, "Ships need their own protection: put a Claim Block aboard and activate it.", ChatFormatting.AQUA);
        line(source, Guide.decayRule(), ChatFormatting.YELLOW);
        return 1;
    }

    private static int create(ServerPlayer player, String rawName) {
        MinecraftServer server = player.server;
        String name = tidy(rawName);
        if (readFailed) {
            return fail(player, "Towns are unavailable. Tell an admin to check the server log.");
        }
        String bad = checkName(server, name, null);
        if (bad != null) {
            return fail(player, bad);
        }
        if (!player.level().dimension().equals(Cubic.LEVEL)) {
            return fail(player, "Towns can only be founded on Earth.");
        }
        if (Explorer.is(player)) {
            return fail(player, "Make your home first with /homestead set, then found the town.");
        }
        IServerPartyAPI party = parties(server).getPartyByMember(player.getUUID());
        if (party != null && !party.getOwner().getUUID().equals(player.getUUID())) {
            return fail(player, "You're already in " + party.getOwner().getUsername() + "'s party. Leave it first with /oparties leave.");
        }
        if (party != null && byParty(party.getId()) != null) {
            return fail(player, "You already have a town: " + byParty(party.getId()).name + ".");
        }
        if (!maySettle(server, player.getUUID(), player.blockPosition())) {
            return fail(player, "This land is claimed by someone else.");
        }
        if (party == null) {
            party = parties(server).createPartyForOwner(player);
            if (party == null) {
                return fail(player, "Could not start a party for the town.");
            }
        }
        // Drop records of dead towns that used this name, and this player's newcomer spot elsewhere.
        TOWNS.removeIf(t -> t.name.equalsIgnoreCase(name) && party(server, t) == null);
        TOWNS.forEach(t -> t.newcomers.remove(player.getUUID()));

        Town town = new Town();
        town.party = party.getId();
        town.mayor = player.getUUID();
        town.name = name;
        place(server, town, player.blockPosition());
        TOWNS.add(town);
        save();
        applyName(server, party, name);
        server.getCommands().sendCommands(player);
        tell(player, "Founded " + name + ", near " + town.place + ". It's hidden and closed until you choose otherwise. See /town help.", ChatFormatting.GREEN);
        // Quietly: with a home here, the land is already the mayor's.
        if (OpenPACServerAPI.get(server).getPlayerConfigManager().getLoadedConfig(player.getUUID()).getEffective(PlayerConfigOptions.ALLOWED_TO_CLAIM)) {
            claimAround(server, player.getUUID(), player.blockPosition());
        }
        if (!isProtected(server, player.blockPosition())) {
            return fail(player, "This land could not be protected. Try /town claim, or ask an admin.");
        }
        var claims = OpenPACServerAPI.get(server).getServerClaimsManager();
        tell(player, "The land around you is protected. The town uses " + claims.getPlayerInfo(player.getUUID()).getClaimCount() + " of "
                + claims.getPlayerFullClaimLimit(player.getUUID()) + " chunks. Add more with /town claim.", ChatFormatting.GRAY);
        return 1;
    }

    private static int list(ServerPlayer player, int page) {
        MinecraftServer server = player.server;
        Comparator<Town> order = Comparator.comparing(t -> t.name.toLowerCase(Locale.ROOT));
        if (player.level().dimension().equals(Cubic.LEVEL)) {
            order = Comparator.comparingDouble(t -> km(player, t));
        }
        List<Town> towns = live(server).filter(t -> t.listed).sorted(order).toList();
        if (towns.isEmpty()) {
            return fail(player, "No towns are listed yet.");
        }
        int pages = (towns.size() + PAGE - 1) / PAGE;
        int at = Math.min(page, pages);
        tell(player, "=== Towns (" + at + "/" + pages + ") ===", ChatFormatting.GOLD);
        for (Town t : towns.subList((at - 1) * PAGE, Math.min(towns.size(), at * PAGE))) {
            player.sendSystemMessage(Component.literal(" " + t.name).withStyle(ChatFormatting.AQUA)
                    .append(Component.literal(": near " + t.place + distance(player, t) + (t.open ? ", open to join" : "")).withStyle(ChatFormatting.GRAY)));
        }
        tell(player, "Go there by ship with /warpcourse town <name>.", ChatFormatting.GRAY);
        return towns.size();
    }

    private static int info(CommandContext<CommandSourceStack> ctx, String name) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        MinecraftServer server = player.server;
        Town own = townOf(server, player.getUUID());
        Town town = name == null ? own : byName(server, name);
        // Say the same thing for a hidden town as for one that doesn't exist.
        if (town == null || !(town.listed || town == own || player.hasPermissions(2))) {
            return fail(player, name == null ? "You aren't in a town. Try /town list or /town create <name>." : "No listed town is called \"" + name + "\".");
        }
        IServerPartyAPI party = party(server, town);
        tell(player, "=== " + town.name + " ===", ChatFormatting.GOLD);
        tell(player, "Near " + town.place + distance(player, town), ChatFormatting.GRAY);
        tell(player, "Mayor: " + party.getOwner().getUsername() + ", members: " + party.getMemberCount(), ChatFormatting.GRAY);
        tell(player, (town.open ? "Open to newcomers" : "By invitation only") + ", " + (town.listed ? "on the town list" : "hidden from the town list"), ChatFormatting.GRAY);
        if ((town == own || player.hasPermissions(2)) && !town.newcomers.isEmpty()) {
            tell(player, "Newcomers (can't build yet): " + String.join(", ", town.newcomers.values()), ChatFormatting.GRAY);
        }
        return 1;
    }

    private static int join(ServerPlayer player, String name) {
        MinecraftServer server = player.server;
        UUID id = player.getUUID();
        Town town = byName(server, name);
        if (town == null || !(town.listed || town.open)) {
            return fail(player, "No listed town is called \"" + name.trim() + "\".");
        }
        if (parties(server).getPartyByMember(id) != null) {
            return fail(player, "Leave your current party first with /oparties leave.");
        }
        if (!town.open) {
            return fail(player, town.name + " is by invitation only. Ask its mayor for an invitation.");
        }
        Town current = townOf(server, id);
        if (current == town) {
            return fail(player, "You're already a newcomer in " + town.name + ".");
        }
        if (current != null) {
            current.newcomers.remove(id);
        }
        String username = player.getGameProfile().getName();
        town.newcomers.put(id, username);
        save();
        tell(player, "Welcome to " + town.name + "! You're a newcomer: build outside its claimed land until its staff trust you.", ChatFormatting.GREEN);
        party(server, town).getOnlineMemberStream().forEach(m ->
                tell(m, username + " joined " + town.name + " as a newcomer. /town trust " + username + " lets them build.", ChatFormatting.AQUA));
        return 1;
    }

    private static int leave(ServerPlayer player) {
        UUID id = player.getUUID();
        if (parties(player.server).getPartyByMember(id) != null) {
            // Members leave through the claims mod, which knows its own rules for owners.
            tell(player, "You're a full member. Use /oparties leave (mayors: transfer the party, or destroy it).", ChatFormatting.YELLOW);
            return 0;
        }
        Town town = townOf(player.server, id);
        if (town == null) {
            return fail(player, "You aren't in a town.");
        }
        town.newcomers.remove(id);
        save();
        tell(player, "You left " + town.name + ".", ChatFormatting.GREEN);
        return 1;
    }

    private static int trust(ServerPlayer player, Town town, IServerPartyAPI party, String name) {
        Map.Entry<UUID, String> found = newcomer(player.server, town, name);
        if (found == null) {
            return fail(player, name + " isn't a newcomer here. To add someone else, use /oparties member invite " + name + ".");
        }
        UUID id = found.getKey();
        if (parties(player.server).getPartyByMember(id) != null) {
            town.newcomers.remove(id);
            save();
            return fail(player, found.getValue() + " has since joined another party.");
        }
        // addMember skips the limit that an invitation would check.
        if (party.getMemberCount() >= ServerConfig.CONFIG.maxPartyMembers.get()) {
            return fail(player, "The town is full: a party can have " + ServerConfig.CONFIG.maxPartyMembers.get() + " members.");
        }
        if (party.addMember(id, PartyMemberRank.MEMBER, found.getValue()) == null) {
            return fail(player, "Could not add " + found.getValue() + " to the town's party.");
        }
        town.newcomers.remove(id);
        save();
        tell(player, found.getValue() + " can now build in " + town.name + " and use members' ships.", ChatFormatting.GREEN);
        ServerPlayer online = player.server.getPlayerList().getPlayer(id);
        if (online != null) {
            player.server.getCommands().sendCommands(online);
            tell(online, "You can now build in " + town.name + ".", ChatFormatting.GREEN);
        }
        return 1;
    }

    private static int remove(ServerPlayer player, Town town, String name) {
        Map.Entry<UUID, String> found = newcomer(player.server, town, name);
        if (found == null) {
            return fail(player, name + " isn't a newcomer here. For a member, use /oparties member kick " + name + ".");
        }
        town.newcomers.remove(found.getKey());
        save();
        tell(player, found.getValue() + " is no longer a newcomer in " + town.name + ".", ChatFormatting.GREEN);
        return 1;
    }

    private static int move(ServerPlayer player, Town town, IServerPartyAPI party) {
        if (!player.level().dimension().equals(Cubic.LEVEL)) {
            return fail(player, "The town centre has to be on Earth.");
        }
        IPlayerChunkClaimAPI claim = OpenPACServerAPI.get(player.server).getServerClaimsManager().get(Cubic.LEVEL.location(), player.blockPosition());
        if (claim == null || !claim.getPlayerId().equals(party.getOwner().getUUID())) {
            return fail(player, "Stand on the town's own claimed land.");
        }
        place(player.server, town, player.blockPosition());
        save();
        tell(player, "Visitors now arrive here, near " + town.place + ".", ChatFormatting.GREEN);
        return 1;
    }

    private static int rename(ServerPlayer player, Town town, IServerPartyAPI party, String rawName) {
        String name = tidy(rawName);
        String bad = checkName(player.server, name, town);
        if (bad != null) {
            return fail(player, bad);
        }
        town.name = name;
        save();
        applyName(player.server, party, name);
        tell(player, "The town is now called " + name + ".", ChatFormatting.GREEN);
        return 1;
    }

    private static int delete(CommandSourceStack source, String name) {
        Town town = byName(source.getServer(), name);
        if (town == null) {
            source.sendFailure(Component.literal("No town is called \"" + name + "\"."));
            return 0;
        }
        TOWNS.remove(town);
        save();
        source.sendSuccess(() -> Component.literal("Deleted the town record of " + town.name
                + ". Its party and claims remain; manage those with /oparties and /oclaims.").withStyle(ChatFormatting.GREEN), true);
        return 1;
    }

    private static int set(ServerPlayer player, Town town, Consumer<Town> change, String message) {
        change.accept(town);
        save();
        tell(player, message, ChatFormatting.GREEN);
        return 1;
    }

    private static int claim(CommandContext<CommandSourceStack> ctx, int radius, boolean claim) throws CommandSyntaxException {
        return staff(ctx, PartyMemberRank.CLAIMER, (player, town, party) -> claimArea(player, party, radius, claim));
    }

    private static int claimArea(ServerPlayer player, IServerPartyAPI party, int radius, boolean claim) {
        var dim = player.level().dimension().location();
        ChunkPos at = player.chunkPosition();
        if (claim && !OpenPACServerAPI.get(player.server).getPlayerConfigManager().getLoadedConfig(player.getUUID()).getEffective(PlayerConfigOptions.ALLOWED_TO_CLAIM)) {
            return fail(player, "An admin has stopped you from claiming land.");
        }
        UUID owner = party.getOwner().getUUID();
        var claims = OpenPACServerAPI.get(player.server).getServerClaimsManager();
        int size = radius * 2 + 1;
        String what = size + "x" + size + " chunks (" + size * 16 + " blocks across)";
        Consumer<AreaClaimResult> done = result -> {
            List<ClaimResult.Type> types = result.getResultTypesStream().toList();
            boolean ok = types.stream().anyMatch(t -> t.success);
            if (ok) {
                tell(player, (claim ? "Protected " : "Released ") + what + ".", ChatFormatting.GREEN);
            }
            types.stream().filter(t -> t.fail).forEach(t -> player.sendSystemMessage(t.message.copy().withStyle(ChatFormatting.RED)));
            if (claim && ok) {
                var info = claims.getPlayerInfo(owner);
                tell(player, "The town uses " + info.getClaimCount() + " of " + claims.getPlayerFullClaimLimit(owner) + " chunks.", ChatFormatting.GRAY);
            }
        };
        if (claim) {
            claims.tryToClaimArea(dim, owner, -1, dim, at.x, at.z, at.x - radius, at.z - radius, at.x + radius, at.z + radius, false, done);
        } else {
            claims.tryToUnclaimArea(dim, owner, dim, at.x, at.z, at.x - radius, at.z - radius, at.x + radius, at.z + radius, false, done);
        }
        return 1;
    }

    // ---- helpers ----

    /** Runs an action if the player holds at least this rank in their town's party. */
    private static int staff(CommandContext<CommandSourceStack> ctx, PartyMemberRank rank, TownAction action) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        IServerPartyAPI party = parties(player.server).getPartyByMember(player.getUUID());
        Town town = party == null ? null : byParty(party.getId());
        if (town == null) {
            return fail(player, "You need to be a full member of a town. Found one with /town create <name>.");
        }
        IPartyMemberAPI member = party.getMemberInfo(player.getUUID());
        if (!member.isOwner() && member.getRank().ordinal() < rank.ordinal()) {
            return fail(player, "Only the town's " + rank.name().toLowerCase(Locale.ROOT) + "s and above can do that. Mayors set ranks with /oparties member rank.");
        }
        if (followMayor(player.server, town, party)) {
            save();
        }
        return action.run(player, town, party);
    }

    private static SuggestionProvider<CommandSourceStack> newcomers() {
        return (ctx, builder) -> {
            ServerPlayer player = ctx.getSource().getPlayer();
            Town town = player == null ? null : townOf(player.server, player.getUUID());
            return SharedSuggestionProvider.suggest(town == null ? List.<String>of() : List.copyOf(town.newcomers.values()), builder);
        };
    }

    private static Map.Entry<UUID, String> newcomer(MinecraftServer server, Town town, String name) {
        // Names change hands, so whoever carries the name right now comes first.
        ServerPlayer online = server.getPlayerList().getPlayerByName(name);
        if (online != null) {
            return town.newcomers.containsKey(online.getUUID()) ? Map.entry(online.getUUID(), online.getGameProfile().getName()) : null;
        }
        return town.newcomers.entrySet().stream().filter(e -> e.getValue().equalsIgnoreCase(name)).findFirst().orElse(null);
    }

    private static String tidy(String name) {
        return name.trim().replaceAll(" +", " ");
    }

    private static String checkName(MinecraftServer server, String name, Town self) {
        if (!NAME.matcher(name).matches()) {
            return "Town names are 3 to 24 letters, digits, spaces, apostrophes or hyphens.";
        }
        Town taken = byName(server, name);
        return taken != null && taken != self ? "There's already a town called " + taken.name + "." : null;
    }

    private static void applyName(MinecraftServer server, IServerPartyAPI party, String name) {
        IPlayerConfigAPI config = OpenPACServerAPI.get(server).getPlayerConfigManager().getLoadedConfig(party.getOwner().getUUID());
        config.tryToSet(PlayerConfigOptions.PARTY_NAME, name);
        config.tryToSet(PlayerConfigOptions.CLAIMS_NAME, name);
    }

    private static void place(MinecraftServer server, Town town, BlockPos pos) {
        town.x = pos.getX();
        town.y = pos.getY();
        town.z = pos.getZ();
        town.place = "an unnamed spot";
        EarthGenerator earth = EarthWarpBridge.getEarthGenerator(server);
        GeoPoint geo = earth == null ? null : earth.grid().tryBlockCentre(pos.getX(), pos.getZ());
        if (geo != null) {
            EarthTowns.Town near = EarthTowns.nearest(geo.latitude(), geo.longitude(), 500.0);
            town.place = near != null ? near.label() : String.format(Locale.US, "%.2f, %.2f", geo.latitude(), geo.longitude());
        }
    }

    private static double km(ServerPlayer player, Town t) {
        return Math.hypot(t.x - player.getX(), t.z - player.getZ()) / 1000.0;
    }

    private static String distance(ServerPlayer player, Town t) {
        return player.level().dimension().equals(Cubic.LEVEL) ? String.format(Locale.US, ", %,.1f km away", km(player, t)) : "";
    }

    private static void line(CommandSourceStack source, String text, ChatFormatting colour) {
        MutableComponent c = Component.literal(text).withStyle(colour);
        source.sendSuccess(() -> c, false);
    }

    private static void tell(ServerPlayer player, String text, ChatFormatting colour) {
        player.sendSystemMessage(Component.literal(text).withStyle(colour));
    }

    private static int fail(ServerPlayer player, String text) {
        tell(player, text, ChatFormatting.RED);
        return 0;
    }
}
