package earthwarpbridge;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import io.earthplatform.geography.GeoPoint;
import io.earthplatform.minecraft.cubic.CubeWorld;
import io.earthplatform.minecraft.cubic.Cubic;
import io.earthplatform.minecraft.cubic.CubicLevel;
import io.earthplatform.minecraft.cubic.ServerCubeWorld;
import io.earthplatform.minecraft.cubic.earth.EarthGenerator;
import io.earthplatform.minecraft.cubic.gen.CubeGenerator;
import io.earthplatform.minecraft.cubic.play.EarthConfig;
import io.earthplatform.minecraft.cubic.play.EarthCountries;
import io.earthplatform.minecraft.cubic.play.EarthPlaces;
import io.earthplatform.minecraft.cubic.play.EarthTowns;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.CommandEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import uk.co.iceconchy.aerowarptics.airship.Airship;
import uk.co.iceconchy.aerowarptics.drive.RiftDriveBlockEntity;
import uk.co.iceconchy.aerowarptics.warp.WarpCourse;
import uk.co.iceconchy.aerowarptics.warp.WarpFailure;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Mod(EarthWarpBridge.MODID)
public class EarthWarpBridge {
    public static final String MODID = "earthwarpbridge";
    public static final Logger LOGGER = LoggerFactory.getLogger("EarthWarpBridge");

    private static final int DEFAULT_ARRIVAL_HEIGHT = 32;
    private static final int MAX_ARRIVAL_HEIGHT = 128;
    private static final int WARMUP_TICKS = 100; // 5 seconds
    private static final long DAMAGE_COOLDOWN_MS = 10_000L; // 10 seconds
    private static final long HOME_COOLDOWN_MS = 15L * 60L * 1000L; // 15 minutes
    private static final double MAX_MOVE_SQ = 0.5 * 0.5;
    private static final Set<String> BLOCKED_EARTH_SUBCOMMANDS = Set.of("goto", "home", "sethome", "delhome", "tp", "random");
    private static final Pattern LAT_LON = Pattern.compile(
            "^\\s*([-+]?\\d+(?:\\.\\d+)?)\\s*[,\\s]\\s*([-+]?\\d+(?:\\.\\d+)?)\\s*$"
    );
    private static final Set<UUID> IN_FLIGHT = ConcurrentHashMap.newKeySet();
    private static final Map<UUID, Homestead> HOMESTEADS = new ConcurrentHashMap<>();
    /** Set when the file could not be read, so a later save can't replace it with an empty one. */
    private static boolean homesteadsUnreadable;
    private static final Map<UUID, Integer> SCOUTS_USED = new ConcurrentHashMap<>();
    /** When players last reset their own home. */
    private static final Map<UUID, Long> LAST_RESET_MS = new ConcurrentHashMap<>();
    private static final String SCOUTS_KEY = "scouts.";
    private static final String RESET_KEY = "reset.";
    private static final String GUIDE_KEY = "guideoff.";
    private static final String ARRIVAL_KEY = "arrival";
    /** Players on their first visit, until they land. */
    private static final Set<UUID> FIRST_VISIT = ConcurrentHashMap.newKeySet();
    /** Where new players arrive, once it has been kept free. */
    private static BlockPos arrival;
    private static final int TOWN_ARRIVAL_HEIGHT = 64;
    private static final ModConfigSpec CONFIG_SPEC;
    private static final ModConfigSpec.IntValue SCOUT_LIMIT;
    private static final ModConfigSpec.IntValue RESET_COOLDOWN_HOURS;
    private static final ModConfigSpec.BooleanValue EXPLORE_FIRST;
    private static final ModConfigSpec.BooleanValue SAFE_TOWNS;

    static {
        ModConfigSpec.Builder config = new ModConfigSpec.Builder();
        SCOUT_LIMIT = config.comment(
                "How many times a player may use /homestead scout before they have to settle with /homestead set.",
                "Scouting is a free teleport anywhere on Earth, so give public servers a limit. 0 is unlimited."
        ).defineInRange("scoutLimit", 0, 0, 10_000);
        RESET_COOLDOWN_HOURS = config.comment(
                "How many hours a player has to wait between resets of their own home with /homestead reset.",
                "A reset gives back their scouting trips, so give public servers a wait. 0 is no wait."
        ).defineInRange("resetCooldownHours", 0, 0, 10_000);
        EXPLORE_FIRST = config.comment(
                "On a dedicated server, let players without a home fly around unharmed until they use /homestead set.",
                "They can't build, fight or take anything until then."
        ).define("exploreFirst", false);
        SAFE_TOWNS = config.comment(
                "Players can't hurt each other on a town's land. Homes that aren't part of a town don't count."
        ).define("safeTowns", true);
        CONFIG_SPEC = config.build();
    }

    /** Towns need Open Parties and Claims, which is optional. */
    static final boolean TOWNS = ModList.get().isLoaded("openpartiesandclaims");
    private static final Map<UUID, Long> LAST_DAMAGE_MS = new ConcurrentHashMap<>();
    private static final Map<UUID, PendingWarmup> PENDING_WARMUPS = new ConcurrentHashMap<>();
    /** Earth Platform's own mark for players it has welcomed. */
    private static final String EARTH_WELCOMED = "earthplatform.welcomed";
    private static volatile Path homesteadFile;

    public EarthWarpBridge(ModContainer container) {
        container.registerConfig(ModConfig.Type.COMMON, CONFIG_SPEC);
        NeoForge.EVENT_BUS.register(this);
        NeoForge.EVENT_BUS.register(new Explorer());
        NeoForge.EVENT_BUS.register(new LocalRain());
        if (TOWNS) {
            NeoForge.EVENT_BUS.register(new SafeTowns());
        }
        LOGGER.info("Earth Warp Bridge initialized (Earth Platform <-> AeroWarptics + Homestead/Home).");
    }

    /** exact is set for towns: their own spot, in blocks, instead of wherever the coordinates land. */
    private record ResolvedSpot(String label, double lat, double lon, BlockPos exact) {
        ResolvedSpot(String label, double lat, double lon) {
            this(label, lat, lon, null);
        }

        int[] block(EarthGenerator earthGen) {
            return exact != null ? new int[]{exact.getX(), exact.getZ()} : earthGen.block(lat, lon);
        }
    }

    private static final class Homestead {
        final int x;
        final int y;
        final int z;
        final float yaw;
        final float pitch;
        final String label;
        final long lockedAtMs;
        long lastHomeMs;

        Homestead(int x, int y, int z, float yaw, float pitch, String label, long lockedAtMs, long lastHomeMs) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.yaw = yaw;
            this.pitch = pitch;
            this.label = label;
            this.lockedAtMs = lockedAtMs;
            this.lastHomeMs = lastHomeMs;
        }
    }

    private enum WarmupKind {
        SCOUT,
        HOME
    }

    private static final class PendingWarmup {
        final WarmupKind kind;
        final double startX;
        final double startY;
        final double startZ;
        final long startedAtMs;
        final ResolvedSpot scoutTarget;
        int ticksRemaining;

        PendingWarmup(WarmupKind kind, double startX, double startY, double startZ, long startedAtMs, ResolvedSpot scoutTarget, int ticksRemaining) {
            this.kind = kind;
            this.startX = startX;
            this.startY = startY;
            this.startZ = startZ;
            this.startedAtMs = startedAtMs;
            this.scoutTarget = scoutTarget;
            this.ticksRemaining = ticksRemaining;
        }
    }

    @SubscribeEvent
    public void onServerStarting(ServerStartingEvent event) {
        homesteadFile = event.getServer().getWorldPath(LevelResource.ROOT).resolve("earth_homesteads.properties");
        loadHomesteads();
        if (TOWNS) {
            Towns.load(event.getServer());
            Decay.load(event.getServer());
        }
    }

    @SubscribeEvent
    public void onServerStopping(ServerStoppingEvent event) {
        saveHomesteads();
        PENDING_WARMUPS.clear();
        IN_FLIGHT.clear();
        Guide.clear();
        if (TOWNS) {
            Decay.save(event.getServer());
        }
    }

    @SubscribeEvent
    public void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        // Only Earth worlds have anywhere to scout; stay quiet in ordinary single-player worlds.
        if (getEarthGenerator(player.server) == null) {
            return;
        }
        if (TOWNS) {
            Decay.seen(player);
            checkHome(player);
        }
        if (HOMESTEADS.containsKey(player.getUUID())) {
            return;
        }
        if (!player.getTags().contains(EARTH_WELCOMED)) {
            FIRST_VISIT.add(player.getUUID());
        }
        // Earth Platform's welcome is about 20 lines of map credits and a tip to use /earth visit, which would
        // bury this guide. Skip it, unless it also has to offer the choice of a starting place.
        if (!EarthConfig.PLAYERS_CHOOSE_START.get()) {
            player.addTag(EARTH_WELCOMED);
        }
    }

    @SubscribeEvent
    public void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            Guide.forget(player.getUUID());
            FIRST_VISIT.remove(player.getUUID());
        }
    }

    /** What time away did to this player's home: protect it again if it is still free, or let them pick another. */
    private static void checkHome(ServerPlayer player) {
        Homestead home = HOMESTEADS.get(player.getUUID());
        if (home == null) {
            return;
        }
        BlockPos pos = new BlockPos(home.x, home.y, home.z);
        if (!Towns.maySettle(player.server, player.getUUID(), pos) && !Towns.isServerLand(player.server, pos)) {
            HOMESTEADS.remove(player.getUUID());
            SCOUTS_USED.remove(player.getUUID());
            Guide.OFF.remove(player.getUUID());
            player.setRespawnPosition(net.minecraft.world.level.Level.OVERWORLD, null, 0.0f, false, false);
            saveHomesteads();
            player.sendSystemMessage(Component.literal(
                    "The land around " + home.label + " belongs to someone else now, so it's no longer your home. You can scout and settle again."
            ).withStyle(ChatFormatting.GOLD));
        } else if (Towns.protectHome(player, pos)) {
            player.sendSystemMessage(Component.literal("The land around " + home.label + " wasn't protected. It is again now.").withStyle(ChatFormatting.GREEN));
        }
    }

    /** Everyone on a server arrives at the same spot, so keep it from being claimed or wrecked. Done once per world. */
    static void landed(ServerPlayer player) {
        if (FIRST_VISIT.remove(player.getUUID()) && TOWNS && arrival == null && player.server.isDedicatedServer() && !homesteadsUnreadable) {
            arrival = player.blockPosition();
            Towns.keepFree(player.server, arrival);
            saveHomesteads();
            LOGGER.info("Protected the arrival area around {} as a server claim.", arrival);
        }
    }

    static boolean exploreFirst() {
        return EXPLORE_FIRST.get();
    }

    static boolean safeTowns() {
        return SAFE_TOWNS.get();
    }

    static boolean hasHome(UUID id) {
        return HOMESTEADS.containsKey(id);
    }

    static int scoutsUsed(UUID id) {
        return SCOUTS_USED.getOrDefault(id, 0);
    }

    /** "10 trips", or nothing when they are unlimited. */
    static String scoutsLeft(UUID id) {
        int limit = SCOUT_LIMIT.get();
        int left = Math.max(0, limit - scoutsUsed(id));
        return limit == 0 ? "" : left + (left == 1 ? " trip" : " trips");
    }

    private static int runCredits(CommandSourceStack source) {
        EarthGenerator earthGen = getEarthGenerator(source.getServer());
        String credits = earthGen == null ? "" : earthGen.credits();
        source.sendSuccess(() -> Component.literal(credits.isEmpty() ? "This world has no map data credits." : credits).withStyle(ChatFormatting.GRAY), false);
        return 1;
    }

    @SubscribeEvent
    public void onLivingDamage(LivingDamageEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getNewDamage() > 0.0f) {
            LAST_DAMAGE_MS.put(player.getUUID(), System.currentTimeMillis());
        }
    }

    @SubscribeEvent
    public void onCommand(CommandEvent event) {
        CommandSourceStack source = event.getParseResults().getContext().getSource();
        if (!(source.getEntity() instanceof ServerPlayer player) || source.hasPermission(2)) {
            return;
        }
        String raw = event.getParseResults().getReader().getString().trim();
        if (raw.startsWith("/")) {
            raw = raw.substring(1).trim();
        }
        String[] parts = raw.split("\\s+");
        if (parts.length >= 2 && parts[0].equalsIgnoreCase("earth")) {
            String sub = parts[1].toLowerCase(Locale.ROOT);
            if (BLOCKED_EARTH_SUBCOMMANDS.contains(sub)) {
                event.setCanceled(true);
                if (HOMESTEADS.containsKey(player.getUUID())) {
                    player.sendSystemMessage(Component.literal(
                            "Direct /earth " + sub + " is disabled in survival. Use /home to return to your homestead or /warpcourse on an airship."
                    ).withStyle(ChatFormatting.RED));
                } else {
                    player.sendSystemMessage(Component.literal(
                            "Direct /earth " + sub + " is disabled in survival. Use /homestead scout <place> to pick your starting spot, then /homestead set."
                    ).withStyle(ChatFormatting.RED));
                }
            }
        }
    }

    /** The lava mixins are optional, so an Earth Platform update can switch them off without an error. Say so in the log. */
    @SubscribeEvent
    public void onServerStarted(net.neoforged.neoforge.event.server.ServerStartedEvent event) {
        try {
            var cavity = Class.forName("io.earthplatform.minecraft.cubic.gen.Underground")
                    .getDeclaredMethod("cavity", int.class, int.class, int.class, int.class);
            cavity.setAccessible(true);
            // 200 blocks under ground that is 1000 high: lava only if the depth is measured from the ground
            if (((net.minecraft.world.level.block.state.BlockState) cavity.invoke(null, 800, 1000, 63, 118))
                    .is(net.minecraft.world.level.block.Blocks.LAVA)) {
                LOGGER.info("Cave lava follows the local ground level.");
                return;
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            LOGGER.debug("Could not check cave lava", e);
        }
        LOGGER.warn("Cave lava change is off: this Earth Platform version places lava differently. High land will have no cave lava.");
    }

    @SubscribeEvent
    public void onServerTick(ServerTickEvent.Post event) {
        if (TOWNS) {
            ClaimGuard.takePuller(); // a lever pull never outlives its tick
            if (event.getServer().getTickCount() % 100 == 0) {
                Towns.tend(event.getServer());
                Decay.tick(event.getServer());
            }
        }
        if (event.getServer().getTickCount() % 20 == 0) {
            if (getEarthGenerator(event.getServer()) != null) {
                Explorer.tick(event.getServer());
            }
            Guide.tick(event.getServer());
        }
        if (PENDING_WARMUPS.isEmpty()) {
            return;
        }
        MinecraftServer server = event.getServer();
        Iterator<Map.Entry<UUID, PendingWarmup>> it = PENDING_WARMUPS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, PendingWarmup> entry = it.next();
            UUID id = entry.getKey();
            PendingWarmup warmup = entry.getValue();
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player == null || !player.isAlive()) {
                it.remove();
                continue;
            }
            Long lastDmg = LAST_DAMAGE_MS.get(id);
            if (lastDmg != null && lastDmg >= warmup.startedAtMs) {
                it.remove();
                player.sendSystemMessage(Component.literal("Teleport cancelled: you took damage.").withStyle(ChatFormatting.RED));
                continue;
            }
            String unsafe = checkSafe(player, false);
            if (unsafe != null) {
                it.remove();
                player.sendSystemMessage(Component.literal("Teleport cancelled: " + unsafe).withStyle(ChatFormatting.RED));
                continue;
            }
            double dx = player.getX() - warmup.startX;
            double dy = player.getY() - warmup.startY;
            double dz = player.getZ() - warmup.startZ;
            if (dx * dx + dy * dy + dz * dz > MAX_MOVE_SQ) {
                it.remove();
                player.sendSystemMessage(Component.literal("Teleport cancelled: you moved.").withStyle(ChatFormatting.RED));
                continue;
            }

            warmup.ticksRemaining--;
            if (warmup.ticksRemaining <= 0) {
                it.remove();
                if (warmup.kind == WarmupKind.HOME) {
                    completeHomeTeleport(server, player);
                } else {
                    completeScoutTeleport(server, player, warmup.scoutTarget);
                }
            } else if (warmup.ticksRemaining % 20 == 0) {
                int secs = warmup.ticksRemaining / 20;
                player.displayClientMessage(Component.literal(
                        "Teleporting in " + secs + "s — stand still..."
                ).withStyle(ChatFormatting.GOLD), true);
            }
        }
    }

    @SubscribeEvent
    public void onRegisterCommands(RegisterCommandsEvent event) {
        CommandDispatcher<CommandSourceStack> dispatcher = event.getDispatcher();
        dispatcher.register(
                Commands.literal("warpcourse")
                        .requires(src -> src.getEntity() instanceof ServerPlayer)
                        .then(Commands.literal("find")
                                .then(Commands.argument("query", StringArgumentType.greedyString())
                                        .executes(ctx -> runFind(ctx.getSource(), StringArgumentType.getString(ctx, "query")))))
                        .then(Commands.literal("height")
                                .then(Commands.argument("blocks", IntegerArgumentType.integer(6, MAX_ARRIVAL_HEIGHT))
                                        .then(Commands.argument("place", StringArgumentType.greedyString())
                                                .suggests(EarthWarpBridge::suggestPlaces)
                                                .executes(ctx -> runCourse(
                                                        ctx.getSource(),
                                                        StringArgumentType.getString(ctx, "place"),
                                                        IntegerArgumentType.getInteger(ctx, "blocks")
                                                )))))
                        .then(Commands.argument("place", StringArgumentType.greedyString())
                                .suggests(EarthWarpBridge::suggestPlaces)
                                .executes(ctx -> runCourse(
                                        ctx.getSource(),
                                        StringArgumentType.getString(ctx, "place"),
                                        DEFAULT_ARRIVAL_HEIGHT
                                )))
        );
        dispatcher.register(Commands.literal("guide")
                .requires(src -> src.getEntity() instanceof ServerPlayer)
                .executes(ctx -> Guide.show(ctx.getSource().getPlayerOrException()))
                .then(Commands.literal("off").executes(ctx -> Guide.off(ctx.getSource().getPlayerOrException())))
                .then(Commands.literal("done").executes(ctx -> Guide.finish(ctx.getSource().getPlayerOrException()))));
        if (TOWNS) {
            Towns.register(dispatcher);
            dispatcher.register(Commands.literal("warpcourse").then(Commands.literal("town")
                    .then(Commands.argument("town", StringArgumentType.greedyString())
                            .suggests(Towns.suggestReachable())
                            .executes(ctx -> runTownCourse(ctx.getSource(), StringArgumentType.getString(ctx, "town"))))));
            dispatcher.register(Commands.literal("homestead").then(Commands.literal("scout").then(Commands.literal("town")
                    .then(Commands.argument("town", StringArgumentType.greedyString())
                            .suggests(Towns.suggestReachable())
                            .executes(ctx -> runTownScout(ctx.getSource(), StringArgumentType.getString(ctx, "town")))))));
        }

        dispatcher.register(
                Commands.literal("homestead")
                        .requires(src -> src.getEntity() instanceof ServerPlayer)
                        .then(Commands.literal("find")
                                .then(Commands.argument("query", StringArgumentType.greedyString())
                                        .executes(ctx -> runFind(ctx.getSource(), StringArgumentType.getString(ctx, "query")))))
                        .then(Commands.literal("scout")
                                .then(Commands.argument("place", StringArgumentType.greedyString())
                                        .suggests(EarthWarpBridge::suggestPlaces)
                                        .executes(ctx -> runScout(ctx.getSource(), StringArgumentType.getString(ctx, "place")))))
                        .then(Commands.literal("set")
                                .executes(ctx -> runSetHomestead(ctx.getSource(), "Homestead"))
                                .then(Commands.argument("name", StringArgumentType.greedyString())
                                        .executes(ctx -> runSetHomestead(ctx.getSource(), StringArgumentType.getString(ctx, "name")))))
                        .then(Commands.literal("move")
                                .executes(ctx -> runMoveHomestead(ctx.getSource(), null))
                                .then(Commands.argument("name", StringArgumentType.greedyString())
                                        .executes(ctx -> runMoveHomestead(ctx.getSource(), StringArgumentType.getString(ctx, "name")))))
                        .then(Commands.literal("credits")
                                .executes(ctx -> runCredits(ctx.getSource())))
                        .then(Commands.literal("status")
                                .executes(ctx -> runHomesteadStatus(ctx.getSource())))
                        .then(Commands.literal("reset")
                                .executes(ctx -> runResetOwn(ctx.getSource(), false))
                                .then(Commands.literal("confirm")
                                        .executes(ctx -> runResetOwn(ctx.getSource(), true)))
                                .then(Commands.argument("player", EntityArgument.player())
                                        .requires(src -> src.hasPermission(2))
                                        .executes(ctx -> runResetHomestead(ctx.getSource(), EntityArgument.getPlayer(ctx, "player")))))
        );

        dispatcher.register(
                Commands.literal("home")
                        .requires(src -> src.getEntity() instanceof ServerPlayer)
                        .executes(ctx -> runHome(ctx.getSource()))
        );

        dispatcher.register(
                Commands.literal("whereami")
                        .requires(src -> src.getEntity() instanceof ServerPlayer)
                        .executes(ctx -> runWhereAmI(ctx.getSource()))
        );
    }

    @SubscribeEvent
    public void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.getLevel().isClientSide() || event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        // Shift+Right-Click a Sign aboard an airship to lock its text as the Rift Drive course.
        if (!player.isShiftKeyDown()) {
            return;
        }
        BlockEntity be = event.getLevel().getBlockEntity(event.getPos());
        if (!(be instanceof SignBlockEntity sign)) {
            return;
        }
        Airship ship = Airship.containing(sign);
        if (ship == null) {
            ship = Airship.aboard(player);
        }
        if (ship == null) {
            return;
        }
        RiftDriveBlockEntity drive = ship.machine(RiftDriveBlockEntity.class);
        if (drive == null) {
            return;
        }

        String query = readSignQuery(sign, player);
        if (query.isEmpty()) {
            return;
        }

        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        plotCourse(player.createCommandSourceStack(), player, ship, drive, null, query, DEFAULT_ARRIVAL_HEIGHT);
    }

    private static String readSignQuery(SignBlockEntity sign, ServerPlayer player) {
        SignText text = sign.getText(sign.isFacingFrontText(player));
        List<String> parts = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            String line = text.getMessage(i, false).getString().trim();
            if (line.isEmpty()) {
                continue;
            }
            if (i == 0 && (line.equalsIgnoreCase("[warp]") || line.equalsIgnoreCase("warp") || line.equalsIgnoreCase("[course]"))) {
                continue;
            }
            parts.add(line);
        }
        return String.join(" ", parts).trim();
    }

    private static CompletableFuture<Suggestions> suggestPlaces(
            CommandContext<CommandSourceStack> ctx,
            SuggestionsBuilder builder
    ) {
        List<String> suggestions = new ArrayList<>();
        for (EarthPlaces.Place p : EarthPlaces.all()) {
            suggestions.add(p.name());
        }
        suggestions.add("find");
        return SharedSuggestionProvider.suggest(suggestions, builder);
    }

    private static int runFind(CommandSourceStack source, String query) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            return 0;
        }
        EarthGenerator earthGen = getEarthGenerator(source.getServer());
        List<ResolvedSpot> matches = findMatches(query, 8);
        if (matches.isEmpty()) {
            source.sendFailure(Component.literal("No Earth locations matched \"" + query + "\".").withStyle(ChatFormatting.RED));
            return 0;
        }

        source.sendSuccess(() -> Component.literal("Earth matches for \"" + query + "\":").withStyle(ChatFormatting.GOLD), false);
        for (ResolvedSpot spot : matches) {
            String extra = "";
            if (earthGen != null && player.level().dimension().equals(Cubic.LEVEL)) {
                int[] xz = earthGen.block(spot.lat(), spot.lon());
                double km = Math.hypot(xz[0] - player.getX(), xz[1] - player.getZ()) / 1000.0;
                extra = String.format(Locale.US, " (%.1f km | X %d, Z %d)", km, xz[0], xz[1]);
            }
            String line = String.format(Locale.US, " - %s [%.4f, %.4f]%s", spot.label(), spot.lat(), spot.lon(), extra);
            source.sendSuccess(() -> Component.literal(line).withStyle(ChatFormatting.AQUA), false);
        }
        if (HOMESTEADS.containsKey(player.getUUID())) {
            source.sendSuccess(() -> Component.literal("Use /warpcourse <name> or /warpcourse <lat> <lon> while aboard your airship.").withStyle(ChatFormatting.GRAY), false);
        } else {
            source.sendSuccess(() -> Component.literal("Use /homestead scout <name or lat lon> to visit, then /homestead set [name] when you like it.").withStyle(ChatFormatting.GRAY), false);
        }
        return matches.size();
    }

    /** A town this player may travel to, or empty after telling them why not. */
    private static int runWhereAmI(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            return 0;
        }
        EarthGenerator earthGen = getEarthGenerator(source.getServer());
        if (earthGen == null || !player.level().dimension().equals(Cubic.LEVEL)) {
            source.sendFailure(Component.literal("You're not on Earth right now.").withStyle(ChatFormatting.RED));
            return 0;
        }
        GeoPoint here = earthGen.grid().tryGeographic(player.getX(), player.getZ());
        if (here == null) {
            source.sendFailure(Component.literal("This spot is off the edge of the map.").withStyle(ChatFormatting.RED));
            return 0;
        }
        for (Component line : whereLines(here.latitude(), here.longitude())) {
            source.sendSuccess(() -> line, false);
        }
        return 1;
    }

    /** The coordinates copy in the form /homestead scout and /warpcourse accept. Five decimals is about a metre. */
    static List<Component> whereLines(double lat, double lon) {
        String coords = String.format(Locale.US, "%.5f, %.5f", lat, lon);
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal("You're here: " + nearTown(lat, lon)).withStyle(ChatFormatting.GOLD));
        lines.add(Component.literal(coords + " ").withStyle(ChatFormatting.AQUA)
                .append(button("[Copy]", new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, coords), "Copy the coordinates"))
                .append(" ")
                .append(button("[Satellite view]", new ClickEvent(ClickEvent.Action.OPEN_URL, satelliteUrl(lat, lon)), "Open Google Maps, centred on you")));
        return lines;
    }

    private static Component button(String label, ClickEvent click, String hover) {
        return Component.literal(label).withStyle(Style.EMPTY
                .withColor(ChatFormatting.GREEN)
                .withUnderlined(true)
                .withClickEvent(click)
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(hover))));
    }

    public static String satelliteUrl(double lat, double lon) {
        return String.format(Locale.US,
                "https://www.google.com/maps/@?api=1&map_action=map&center=%.5f%%2C%.5f&zoom=17&basemap=satellite", lat, lon);
    }

    /** Names a spot by its nearest town, for example "6.3 km from Grindelwald, Bern, Switzerland". */
    public static String nearTown(double lat, double lon) {
        EarthTowns.Town near = EarthTowns.nearest(lat, lon, 500.0);
        return near == null ? "Far from any town"
                : String.format(Locale.US, "%.1f km from %s", kmBetween(lat, lon, near.latitude(), near.longitude()), near.label());
    }

    public record FoundPlace(String label, double lat, double lon) {
    }

    /** The same matches as /homestead find, for the map's search box. */
    public static List<FoundPlace> findPlaces(String query, int limit) {
        return findMatches(query, limit).stream().map(s -> new FoundPlace(s.label(), s.lat(), s.lon())).toList();
    }

    public static double kmBetween(double lat1, double lon1, double lat2, double lon2) {
        double a = Math.pow(Math.sin(Math.toRadians(lat2 - lat1) / 2), 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) * Math.pow(Math.sin(Math.toRadians(lon2 - lon1) / 2), 2);
        return 2 * 6371.0 * Math.asin(Math.min(1.0, Math.sqrt(a)));
    }

    private static Optional<ResolvedSpot> townSpot(CommandSourceStack source, ServerPlayer player, String name) {
        Towns.Town town = Towns.reachable(source.getServer(), player.getUUID(), name);
        if (town == null) {
            source.sendFailure(Component.literal("No listed town is called \"" + name.trim() + "\". See /town list.").withStyle(ChatFormatting.RED));
            return Optional.empty();
        }
        return Optional.of(new ResolvedSpot(town.name, 0, 0, town.pos()));
    }

    private static int runTownCourse(CommandSourceStack source, String name) {
        ServerPlayer player = source.getPlayer();
        Optional<ResolvedSpot> spot = player == null ? Optional.empty() : townSpot(source, player, name);
        return spot.isEmpty() ? 0 : runCourse(source, spot.get(), name, TOWN_ARRIVAL_HEIGHT);
    }

    private static int runTownScout(CommandSourceStack source, String name) {
        ServerPlayer player = source.getPlayer();
        Optional<ResolvedSpot> spot = player == null ? Optional.empty() : townSpot(source, player, name);
        return spot.isEmpty() ? 0 : runScout(source, spot.get(), name);
    }

    private static int runCourse(CommandSourceStack source, String query, int arrivalHeight) {
        return runCourse(source, null, query, arrivalHeight);
    }

    private static int runCourse(CommandSourceStack source, ResolvedSpot known, String query, int arrivalHeight) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            return 0;
        }
        Airship ship = Airship.aboard(player);
        if (ship == null) {
            source.sendFailure(Component.literal("You must be standing aboard an assembled airship to plot a warp course.").withStyle(ChatFormatting.RED));
            return 0;
        }
        RiftDriveBlockEntity drive = ship.machine(RiftDriveBlockEntity.class);
        if (drive == null) {
            source.sendFailure(Component.literal("This airship does not have a Rift Drive installed.").withStyle(ChatFormatting.RED));
            return 0;
        }
        return plotCourse(source, player, ship, drive, known, query, arrivalHeight);
    }

    private static int plotCourse(
            CommandSourceStack source,
            ServerPlayer player,
            Airship ship,
            RiftDriveBlockEntity drive,
            ResolvedSpot known,
            String query,
            int arrivalHeight
    ) {
        MinecraftServer server = source.getServer();
        ServerLevel earthLevel = server.getLevel(Cubic.LEVEL);
        EarthGenerator earthGen = getEarthGenerator(server);
        if (earthLevel == null || earthGen == null) {
            source.sendFailure(Component.literal("This world is not running the Earth Platform dimension.").withStyle(ChatFormatting.RED));
            return 0;
        }
        if (!player.level().dimension().equals(Cubic.LEVEL)) {
            source.sendFailure(Component.literal("Your airship must be in the Earth dimension to plot an Earth course.").withStyle(ChatFormatting.RED));
            return 0;
        }

        Optional<ResolvedSpot> maybeSpot = known != null ? Optional.of(known) : resolveBest(query);
        if (maybeSpot.isEmpty()) {
            source.sendFailure(Component.literal("Could not find Earth location \"" + query + "\". Try /warpcourse find <name> or /warpcourse <lat> <lon>.").withStyle(ChatFormatting.RED));
            return 0;
        }
        ResolvedSpot spot = maybeSpot.get();

        UUID playerId = player.getUUID();
        if (!IN_FLIGHT.add(playerId)) {
            source.sendFailure(Component.literal("Already fetching Earth elevation for a course—wait a moment.").withStyle(ChatFormatting.YELLOW));
            return 0;
        }

        int[] xz = spot.block(earthGen);
        int targetX = xz[0];
        int targetZ = xz[1];
        double km = Math.hypot(targetX - player.getX(), targetZ - player.getZ()) / 1000.0;

        source.sendSuccess(() -> Component.literal(
                String.format(Locale.US, "Plotting course to %s (%.1f km)... fetching terrain elevation...", spot.label(), km)
        ).withStyle(ChatFormatting.GRAY), false);

        CompletableFuture.supplyAsync(() -> {
            earthGen.prepareNear(targetX, targetZ);
            int groundY = spot.exact() != null ? Math.max(earthGen.seaLevel(), spot.exact().getY()) : earthGen.seaLevel();
            for (int dx = -16; dx <= 16; dx += 8) {
                for (int dz = -16; dz <= 16; dz += 8) {
                    int sy = earthGen.surfaceY(targetX + dx, targetZ + dz);
                    int wy = earthGen.waterY(targetX + dx, targetZ + dz);
                    if (sy > CubeGenerator.UNKNOWN_Y) {
                        groundY = Math.max(groundY, sy);
                    }
                    if (wy > CubeGenerator.UNKNOWN_Y) {
                        groundY = Math.max(groundY, wy);
                    }
                }
            }
            return groundY;
        }, Util.ioPool()).whenComplete((groundY, err) -> server.execute(() -> {
            IN_FLIGHT.remove(playerId);
            ServerPlayer online = server.getPlayerList().getPlayer(playerId);
            if (online == null) {
                return;
            }
            if (err != null || groundY == null) {
                LOGGER.warn("Failed to fetch elevation for {}: {}", spot.label(), err == null ? "null" : err.toString());
                online.sendSystemMessage(Component.literal("Failed to fetch Earth elevation for " + spot.label() + ".").withStyle(ChatFormatting.RED));
                return;
            }

            Airship currentShip = Airship.aboard(online);
            if (currentShip == null) {
                online.sendSystemMessage(Component.literal("Course cancelled: stay aboard your airship while plotting.").withStyle(ChatFormatting.RED));
                return;
            }
            RiftDriveBlockEntity currentDrive = currentShip.machine(RiftDriveBlockEntity.class);
            if (currentDrive == null) {
                online.sendSystemMessage(Component.literal("Course cancelled: no Rift Drive found on your airship.").withStyle(ChatFormatting.RED));
                return;
            }

            BlockPos targetPos = new BlockPos(targetX, groundY, targetZ);
            WarpFailure result = currentDrive.setFixCourse(online, Cubic.LEVEL, targetPos, arrivalHeight, spot.label());
            if (result == WarpFailure.UNAUTHORISED && !(TOWNS && ClaimGuard.refusesTouch(online, currentDrive.getBlockPos())) && currentDrive.airship() != null && currentDrive.airship().isActive() && currentShip.isAboard(online)) {
                // Allow plotting from anywhere on the ship (e.g. a bridge/helm >12 blocks from the drive)
                currentDrive.armCourse(WarpCourse.toFix(Cubic.LEVEL, targetPos, arrivalHeight, spot.label()), online.getUUID());
                result = WarpFailure.NONE;
            }
            if (result.isFailure()) {
                String msg = "Could not lock course (" + result.getSerializedName() + ").";
                if (result == WarpFailure.UNAUTHORISED || result == WarpFailure.NO_AIRSHIP) {
                    msg += " Make sure your airship is assembled and you are aboard it.";
                }
                online.sendSystemMessage(Component.literal(msg).withStyle(ChatFormatting.RED));
                return;
            }

            double finalKm = Math.hypot(targetX - online.getX(), targetZ - online.getZ()) / 1000.0;
            int chargePct = Math.round(currentDrive.charge() * 100.0f);
            String readyNote = currentDrive.isRunningFastEnough()
                    ? String.format(Locale.US, "Drive %d%% charged — engage your Rift Drive or flip its lever to warp!", chargePct)
                    : String.format(Locale.US, "Drive %d%% charged (needs %d+ RPM to charge/warp).", chargePct, currentDrive.requiredRpm());
            online.sendSystemMessage(Component.literal(
                    String.format(
                            Locale.US,
                            "Course locked: %s (%.1f km | X %d, Y %d, Z %d | +%dm clearance). %s",
                            spot.label(),
                            finalKm,
                            targetX,
                            groundY,
                            targetZ,
                            arrivalHeight,
                            readyNote
                    )
            ).withStyle(ChatFormatting.AQUA));
        }));

        return 1;
    }

    private static int runScout(CommandSourceStack source, String query) {
        return runScout(source, null, query);
    }

    private static int runScout(CommandSourceStack source, ResolvedSpot known, String query) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            return 0;
        }
        if (HOMESTEADS.containsKey(player.getUUID())) {
            source.sendFailure(Component.literal(
                    "You already locked your homestead. Use /home to return there, or travel by airship with /warpcourse."
            ).withStyle(ChatFormatting.RED));
            return 0;
        }
        if (!player.level().dimension().equals(Cubic.LEVEL)) {
            source.sendFailure(Component.literal("You must be in the Earth dimension to scout.").withStyle(ChatFormatting.RED));
            return 0;
        }
        int limit = SCOUT_LIMIT.get();
        if (limit > 0 && SCOUTS_USED.getOrDefault(player.getUUID(), 0) >= limit) {
            source.sendFailure(Component.literal(
                    "You've used all " + limit + " scouting trips. Settle where you are with /homestead set [name], or " + (Explorer.is(player) ? "fly" : "walk") + " somewhere better first."
            ).withStyle(ChatFormatting.RED));
            return 0;
        }
        if (PENDING_WARMUPS.containsKey(player.getUUID()) || IN_FLIGHT.contains(player.getUUID())) {
            source.sendFailure(Component.literal("You already have a teleport in progress.").withStyle(ChatFormatting.YELLOW));
            return 0;
        }
        String unsafe = Explorer.is(player) ? null : checkSafe(player, true);
        if (unsafe != null) {
            source.sendFailure(Component.literal("Cannot scout right now: " + unsafe).withStyle(ChatFormatting.RED));
            return 0;
        }
        Optional<ResolvedSpot> maybeSpot = known != null ? Optional.of(known) : resolveBest(query);
        if (maybeSpot.isEmpty()) {
            source.sendFailure(Component.literal("Could not find Earth location \"" + query + "\". Try /homestead find <name> or /homestead scout <lat> <lon>.").withStyle(ChatFormatting.RED));
            return 0;
        }
        ResolvedSpot spot = maybeSpot.get();
        if (Explorer.is(player)) { // nothing to escape from, so nothing to wait for
            completeScoutTeleport(source.getServer(), player, spot);
            return 1;
        }
        PENDING_WARMUPS.put(
                player.getUUID(),
                new PendingWarmup(WarmupKind.SCOUT, player.getX(), player.getY(), player.getZ(), System.currentTimeMillis(), spot, WARMUP_TICKS)
        );
        source.sendSuccess(() -> Component.literal(
                "Scouting " + spot.label() + " — stand still for 5 seconds without taking damage..."
        ).withStyle(ChatFormatting.GOLD), false);
        return 1;
    }

    private static int runSetHomestead(CommandSourceStack source, String rawLabel) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            return 0;
        }
        if (HOMESTEADS.containsKey(player.getUUID())) {
            source.sendFailure(Component.literal(
                    "You already have a home. Move it to where you stand with /homestead move, or start over with /homestead reset."
            ).withStyle(ChatFormatting.RED));
            return 0;
        }
        String problem = settleProblem(player);
        if (problem != null) {
            source.sendFailure(Component.literal(problem).withStyle(ChatFormatting.RED));
            return 0;
        }
        String label = cleanLabel(rawLabel);
        BlockPos pos = player.blockPosition();
        Homestead home = new Homestead(pos.getX(), pos.getY(), pos.getZ(), player.getYRot(), player.getXRot(), label, System.currentTimeMillis(), 0L);
        HOMESTEADS.put(player.getUUID(), home);
        PENDING_WARMUPS.remove(player.getUUID());
        player.setRespawnPosition(Cubic.LEVEL, pos, player.getYRot(), true, false);
        saveHomesteads();
        boolean explored = Explorer.end(player);

        source.sendSuccess(() -> Component.literal(String.format(
                Locale.US,
                "Home set: %s (X %d, Y %d, Z %d). You respawn here, and /home brings you back.",
                label, pos.getX(), pos.getY(), pos.getZ()
        )).withStyle(ChatFormatting.GREEN), false);
        if (TOWNS && Towns.protectHome(player, pos)) {
            source.sendSuccess(() -> Component.literal(
                    "The land around it is protected, about 48 blocks across. Only you can build here."
            ).withStyle(ChatFormatting.GREEN), false);
        } else if (TOWNS && !Towns.isProtected(player.server, pos)) {
            source.sendSuccess(() -> Component.literal(
                    "This land isn't protected. Ask your town's staff to claim it with /town claim."
            ).withStyle(ChatFormatting.GOLD), false);
        }
        if (explored) {
            source.sendSuccess(() -> Component.literal("Exploring is over: you can build now, and you can get hurt.").withStyle(ChatFormatting.GOLD), false);
        }
        return 1;
    }

    /** Why this player can't make their home where they stand, or null if they can. */
    private static String settleProblem(ServerPlayer player) {
        if (!player.level().dimension().equals(Cubic.LEVEL)) {
            return "Your home has to be on Earth.";
        }
        if (IN_FLIGHT.contains(player.getUUID()) || PENDING_WARMUPS.containsKey(player.getUUID())) {
            return "You're about to travel. Try again once you've arrived.";
        }
        // The ship would leave, and /home would drop them where its deck used to be.
        if (Airship.aboard(player) != null) {
            return "Your home can't be aboard an airship. Step off onto the ground first.";
        }
        if (TOWNS && Towns.isServerLand(player.server, player.blockPosition())) {
            return "Everyone arrives here, so nobody can settle here. Go somewhere else first.";
        }
        if (Explorer.is(player) && !player.onGround() && !player.isInWater()) {
            return "Land first, then try again.";
        }
        String unsafe = checkSafe(player, true);
        if (unsafe != null) {
            return "You can't make your home here: " + unsafe;
        }
        if (TOWNS && !Towns.maySettle(player.server, player.getUUID(), player.blockPosition())) {
            return "This land is claimed by someone else. Settle outside it, or become a full member of its town first.";
        }
        return null;
    }

    private static String cleanLabel(String raw) {
        String label = raw.trim().replaceAll("[\\r\\n=:]", " ");
        return label.isBlank() ? "Homestead" : label;
    }

    /** Whether dying brings this player to their home, rather than to a bed they slept in since. */
    private static boolean respawnsAt(ServerPlayer player, Homestead home) {
        return Cubic.LEVEL.equals(player.getRespawnDimension()) && new BlockPos(home.x, home.y, home.z).equals(player.getRespawnPosition());
    }

    /** Moves where /home goes. Land stays as it is, so a house left behind doesn't lose its protection. */
    private static int runMoveHomestead(CommandSourceStack source, String rawLabel) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            return 0;
        }
        Homestead old = HOMESTEADS.get(player.getUUID());
        if (old == null) {
            source.sendFailure(Component.literal("You don't have a home to move yet. Make one with /homestead set [name].").withStyle(ChatFormatting.RED));
            return 0;
        }
        String problem = settleProblem(player);
        if (problem != null) {
            source.sendFailure(Component.literal(problem).withStyle(ChatFormatting.RED));
            return 0;
        }
        String label = rawLabel == null ? old.label : cleanLabel(rawLabel);
        BlockPos pos = player.blockPosition();
        // Keeps the time of the last /home, so moving doesn't skip the cooldown.
        HOMESTEADS.put(player.getUUID(), new Homestead(pos.getX(), pos.getY(), pos.getZ(), player.getYRot(), player.getXRot(), label, old.lockedAtMs, old.lastHomeMs));
        boolean respawn = respawnsAt(player, old);
        if (respawn) {
            player.setRespawnPosition(Cubic.LEVEL, pos, player.getYRot(), true, false);
        }
        saveHomesteads();
        source.sendSuccess(() -> Component.literal(String.format(
                Locale.US,
                "Home moved: %s (X %d, Y %d, Z %d). /home brings you here now%s.",
                label, pos.getX(), pos.getY(), pos.getZ(), respawn ? ", and you respawn here" : ""
        )).withStyle(ChatFormatting.GREEN), false);
        if (TOWNS && Towns.protectHome(player, pos)) {
            source.sendSuccess(() -> Component.literal(
                    "The land around it is protected, about 48 blocks across. Land you already had stays yours."
            ).withStyle(ChatFormatting.GREEN), false);
        } else if (TOWNS && !Towns.isProtected(player.server, pos)) {
            source.sendSuccess(() -> Component.literal(
                    "This land isn't protected. In a town, ask its staff to claim it with /town claim. On your own, you may have no land left to claim."
            ).withStyle(ChatFormatting.GOLD), false);
        }
        return 1;
    }

    private static int runHomesteadStatus(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            return 0;
        }
        Homestead home = HOMESTEADS.get(player.getUUID());
        if (home == null) {
            source.sendSuccess(() -> Component.literal(
                    "Homestead: not locked yet. Use /homestead scout <place> to explore, then /homestead set [name] when you find your spot."
            ).withStyle(ChatFormatting.AQUA), false);
            return 1;
        }
        long remainingMs = Math.max(0L, HOME_COOLDOWN_MS - (System.currentTimeMillis() - home.lastHomeMs));
        String cd = remainingMs == 0L ? "ready" : formatDuration(remainingMs);
        source.sendSuccess(() -> Component.literal(String.format(
                Locale.US,
                "Homestead: %s (X %d, Y %d, Z %d) — /home %s.",
                home.label, home.x, home.y, home.z, cd
        )).withStyle(ChatFormatting.AQUA), false);
        return 1;
    }

    /** Takes a player's home away and gives back their scouting trips. Returns false if there was nothing to reset. */
    private static boolean clearHomestead(ServerPlayer player) {
        UUID id = player.getUUID();
        Homestead removed = HOMESTEADS.remove(id);
        PENDING_WARMUPS.remove(id);
        boolean scouted = SCOUTS_USED.remove(id) != null;
        if (removed == null && !scouted) {
            return false;
        }
        Guide.OFF.remove(id);
        if (removed != null) {
            if (respawnsAt(player, removed)) {
                player.setRespawnPosition(net.minecraft.world.level.Level.OVERWORLD, null, 0.0f, false, false);
            }
            if (TOWNS) {
                Towns.releaseHome(player.server, id, new BlockPos(removed.x, removed.y, removed.z));
            }
        }
        return true;
    }

    /** An operator resets someone else. No waiting time, and it doesn't use up the player's own reset. */
    private static int runResetHomestead(CommandSourceStack source, ServerPlayer target) {
        if (!clearHomestead(target)) {
            source.sendFailure(Component.literal(target.getGameProfile().getName() + " did not have a locked homestead or any scouting trips.").withStyle(ChatFormatting.YELLOW));
            return 0;
        }
        saveHomesteads();
        source.sendSuccess(() -> Component.literal(
                "Reset homestead for " + target.getGameProfile().getName() + ". They can use /homestead scout again."
        ).withStyle(ChatFormatting.GREEN), true);
        target.sendSystemMessage(Component.literal(
                "An operator reset your homestead. You can use /homestead scout <place> again."
        ).withStyle(ChatFormatting.YELLOW));
        return 1;
    }

    /** A player resets their own home: first the consequences, then /homestead reset confirm. */
    private static int runResetOwn(CommandSourceStack source, boolean confirmed) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            return 0;
        }
        UUID id = player.getUUID();
        Homestead home = HOMESTEADS.get(id);
        if (home == null) {
            source.sendFailure(Component.literal("You don't have a home to reset.").withStyle(ChatFormatting.RED));
            return 0;
        }
        long waitMs = RESET_COOLDOWN_HOURS.get() * 3_600_000L - (System.currentTimeMillis() - LAST_RESET_MS.getOrDefault(id, 0L));
        if (waitMs > 0L) {
            long hours = (waitMs + 3_599_999L) / 3_600_000L;
            source.sendFailure(Component.literal(
                    "You reset your home recently. You can do it again in " + (waitMs < 3_600_000L ? formatDuration(waitMs) : hours + " hours")
                            + ". Until then, /homestead move can change where /home takes you."
            ).withStyle(ChatFormatting.RED));
            return 0;
        }
        // Resetting can make a player unable to be hurt, so it must not be a way out of a fight or a fall.
        String unsafe = checkSafe(player, true);
        if (unsafe != null) {
            source.sendFailure(Component.literal("Cannot reset your home right now: " + unsafe).withStyle(ChatFormatting.RED));
            return 0;
        }
        boolean losesLand = TOWNS && !Towns.inParty(player.server, id);
        if (!confirmed) {
            source.sendSuccess(() -> Component.literal("This gives up your home, " + home.label + ", so you can scout and choose a new one.").withStyle(ChatFormatting.GOLD), false);
            if (losesLand) {
                source.sendSuccess(() -> Component.literal("The land around it loses its protection at once. Anyone can take what you leave there.").withStyle(ChatFormatting.RED), false);
            }
            if (player.server.isDedicatedServer() && exploreFirst()) {
                source.sendSuccess(() -> Component.literal("You can't build, fight or open anything until you settle again.").withStyle(ChatFormatting.GOLD), false);
            }
            source.sendSuccess(() -> Component.literal("Only want /home to go somewhere else? Stand there and use /homestead move.").withStyle(ChatFormatting.GRAY), false);
            source.sendSuccess(() -> Component.literal("[Reset my home]").withStyle(Style.EMPTY.withColor(ChatFormatting.AQUA)
                    .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, "/homestead reset confirm"))
                    .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal("Click to put /homestead reset confirm in your chat box"))))
                    .append(Component.literal(" or type /homestead reset confirm").withStyle(ChatFormatting.GRAY)), false);
            return 1;
        }
        clearHomestead(player);
        LAST_RESET_MS.put(id, System.currentTimeMillis());
        saveHomesteads();
        source.sendSuccess(() -> Component.literal(
                "Your home is reset. Find a new place with /homestead scout <place>, then use /homestead set [name]."
        ).withStyle(ChatFormatting.GREEN), false);
        return 1;
    }

    private static int runHome(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            return 0;
        }
        Homestead home = HOMESTEADS.get(player.getUUID());
        if (home == null) {
            source.sendFailure(Component.literal(
                    "You haven't locked a homestead yet. Use /homestead scout <place> and /homestead set [name]."
            ).withStyle(ChatFormatting.RED));
            return 0;
        }
        long remainingMs = HOME_COOLDOWN_MS - (System.currentTimeMillis() - home.lastHomeMs);
        if (remainingMs > 0L) {
            source.sendFailure(Component.literal(
                    "/home is on cooldown for " + formatDuration(remainingMs) + "."
            ).withStyle(ChatFormatting.RED));
            return 0;
        }
        if (PENDING_WARMUPS.containsKey(player.getUUID())) {
            source.sendFailure(Component.literal("You already have a teleport in progress.").withStyle(ChatFormatting.YELLOW));
            return 0;
        }
        String unsafe = checkSafe(player, true);
        if (unsafe != null) {
            source.sendFailure(Component.literal("Cannot use /home right now: " + unsafe).withStyle(ChatFormatting.RED));
            return 0;
        }
        PENDING_WARMUPS.put(
                player.getUUID(),
                new PendingWarmup(WarmupKind.HOME, player.getX(), player.getY(), player.getZ(), System.currentTimeMillis(), null, WARMUP_TICKS)
        );
        source.sendSuccess(() -> Component.literal(
                "Returning to " + home.label + " — stand still for 5 seconds without taking damage..."
        ).withStyle(ChatFormatting.GOLD), false);
        return 1;
    }

    private static void completeHomeTeleport(MinecraftServer server, ServerPlayer player) {
        Homestead home = HOMESTEADS.get(player.getUUID());
        ServerLevel earthLevel = server.getLevel(Cubic.LEVEL);
        if (home == null || earthLevel == null) {
            player.sendSystemMessage(Component.literal("Could not teleport home: Earth dimension or homestead missing.").withStyle(ChatFormatting.RED));
            return;
        }
        player.resetFallDistance();
        player.teleportTo(earthLevel, home.x + 0.5, home.y, home.z + 0.5, home.yaw, home.pitch);
        home.lastHomeMs = System.currentTimeMillis();
        saveHomesteads();
        earthLevel.playSound(null, player.blockPosition(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.7f, 1.0f);
        player.sendSystemMessage(Component.literal("Welcome back to " + home.label + "!").withStyle(ChatFormatting.GREEN));
    }

    private static void completeScoutTeleport(MinecraftServer server, ServerPlayer player, ResolvedSpot spot) {
        ServerLevel earthLevel = server.getLevel(Cubic.LEVEL);
        EarthGenerator earthGen = getEarthGenerator(server);
        if (earthLevel == null || earthGen == null || spot == null) {
            player.sendSystemMessage(Component.literal("Could not scout: Earth generator unavailable.").withStyle(ChatFormatting.RED));
            return;
        }
        UUID playerId = player.getUUID();
        if (!IN_FLIGHT.add(playerId)) {
            player.sendSystemMessage(Component.literal("Already fetching Earth terrain — wait a moment.").withStyle(ChatFormatting.YELLOW));
            return;
        }
        int[] xz = spot.block(earthGen);
        int targetX = xz[0];
        int targetZ = xz[1];
        // Don't drop scouts inside someone's walls. A listed town is an invitation, so it's exempt.
        if (TOWNS && spot.exact() == null && !Towns.maySettle(server, playerId, new BlockPos(targetX, 0, targetZ))) {
            IN_FLIGHT.remove(playerId);
            player.sendSystemMessage(Component.literal("That spot is claimed by someone else. Scout somewhere nearby instead.").withStyle(ChatFormatting.RED));
            return;
        }
        player.sendSystemMessage(Component.literal(
                "Loading terrain for " + spot.label() + "..."
        ).withStyle(ChatFormatting.GRAY));

        CompletableFuture.supplyAsync(() -> {
            earthGen.prepareNear(targetX, targetZ);
            int groundY = earthGen.seaLevel();
            for (int dx = -4; dx <= 4; dx += 4) {
                for (int dz = -4; dz <= 4; dz += 4) {
                    int sy = earthGen.surfaceY(targetX + dx, targetZ + dz);
                    int wy = earthGen.waterY(targetX + dx, targetZ + dz);
                    if (sy > CubeGenerator.UNKNOWN_Y) {
                        groundY = Math.max(groundY, sy);
                    }
                    if (wy > CubeGenerator.UNKNOWN_Y) {
                        groundY = Math.max(groundY, wy);
                    }
                }
            }
            return groundY;
        }, Util.ioPool()).whenComplete((groundY, err) -> server.execute(() -> {
            IN_FLIGHT.remove(playerId);
            ServerPlayer online = server.getPlayerList().getPlayer(playerId);
            if (online == null || !online.isAlive()) {
                return;
            }
            if (err != null || groundY == null) {
                LOGGER.warn("Scout failed for {}: {}", spot.label(), err == null ? "null" : err.toString());
                online.sendSystemMessage(Component.literal("Failed to fetch terrain for " + spot.label() + ".").withStyle(ChatFormatting.RED));
                return;
            }
            if (HOMESTEADS.containsKey(playerId)) {
                online.sendSystemMessage(Component.literal("Scout cancelled: you locked your homestead.").withStyle(ChatFormatting.RED));
                return;
            }
            // They stood still for the warmup. Loading can take a while, so walking or jumping since then is fine; falling isn't.
            String unsafe = Explorer.is(online) ? null : checkSafe(online, true, false);
            if (unsafe != null) {
                online.sendSystemMessage(Component.literal("Scout cancelled: " + unsafe).withStyle(ChatFormatting.RED));
                return;
            }
            online.resetFallDistance();
            int arriveY = spot.exact() != null ? spot.exact().getY() : groundY + 1;
            online.teleportTo(earthLevel, targetX + 0.5, arriveY, targetZ + 0.5, online.getYRot(), online.getXRot());
            // Someone may have built on the town's arrival spot since it was set.
            for (int up = 0; spot.exact() != null && up < 64 && !earthLevel.noCollision(online); up++) {
                online.teleportTo(earthLevel, targetX + 0.5, ++arriveY, targetZ + 0.5, online.getYRot(), online.getXRot());
            }
            int used = SCOUTS_USED.merge(playerId, 1, Integer::sum);
            saveHomesteads();
            earthLevel.playSound(null, online.blockPosition(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.7f, 1.0f);
            online.sendSystemMessage(Component.literal(String.format(
                    Locale.US,
                    "Arrived at %s (X %d, Y %d, Z %d). Like it here? Run /homestead set [name] to lock it in.",
                    spot.label(), targetX, arriveY, targetZ
            )).withStyle(ChatFormatting.AQUA));
            int limit = SCOUT_LIMIT.get();
            if (limit > 0) {
                online.sendSystemMessage(Component.literal("Scouting trips left: " + Math.max(0, limit - used) + ".").withStyle(ChatFormatting.GRAY));
            }
        }));
    }

    private static String checkSafe(ServerPlayer player, boolean checkRecentDamage) {
        return checkSafe(player, checkRecentDamage, true);
    }

    private static String checkSafe(ServerPlayer player, boolean checkRecentDamage, boolean needsGround) {
        if (player.isInLava()) {
            return "you are in lava.";
        }
        if (player.isOnFire()) {
            return "you are on fire.";
        }
        if (player.fallDistance >= 1.5f || (needsGround && !player.onGround() && !player.isInWater())) {
            return "you must be standing on solid ground (or in water).";
        }
        if (checkRecentDamage) {
            Long lastDmg = LAST_DAMAGE_MS.get(player.getUUID());
            if (lastDmg != null) {
                long elapsed = System.currentTimeMillis() - lastDmg;
                if (elapsed < DAMAGE_COOLDOWN_MS) {
                    long secs = (DAMAGE_COOLDOWN_MS - elapsed + 999L) / 1000L;
                    return "you took damage recently (wait " + secs + "s).";
                }
            }
        }
        return null;
    }

    private static String formatDuration(long ms) {
        long totalSec = (ms + 999L) / 1000L;
        long mins = totalSec / 60L;
        long secs = totalSec % 60L;
        if (mins > 0) {
            return secs > 0 ? mins + "m " + secs + "s" : mins + "m";
        }
        return secs + "s";
    }

    private static void loadHomesteads() {
        HOMESTEADS.clear();
        SCOUTS_USED.clear();
        LAST_RESET_MS.clear();
        Guide.OFF.clear();
        FIRST_VISIT.clear();
        arrival = null;
        homesteadsUnreadable = false;
        Path file = homesteadFile;
        if (file == null || !Files.exists(file)) {
            return;
        }
        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(file)) {
            props.load(in);
            for (String key : props.stringPropertyNames()) {
                try {
                    if (key.startsWith(SCOUTS_KEY)) {
                        SCOUTS_USED.put(UUID.fromString(key.substring(SCOUTS_KEY.length())), Integer.parseInt(props.getProperty(key)));
                        continue;
                    }
                    if (key.startsWith(RESET_KEY)) {
                        LAST_RESET_MS.put(UUID.fromString(key.substring(RESET_KEY.length())), Long.parseLong(props.getProperty(key)));
                        continue;
                    }
                    if (key.equals(ARRIVAL_KEY)) {
                        String[] at = props.getProperty(key).split(",");
                        arrival = new BlockPos(Integer.parseInt(at[0]), Integer.parseInt(at[1]), Integer.parseInt(at[2]));
                        continue;
                    }
                    if (key.startsWith(GUIDE_KEY)) {
                        Guide.OFF.add(UUID.fromString(key.substring(GUIDE_KEY.length())));
                        continue;
                    }
                    UUID id = UUID.fromString(key);
                    String[] parts = props.getProperty(key).split("\\|", 8);
                    if (parts.length < 7) {
                        continue;
                    }
                    int x = Integer.parseInt(parts[0]);
                    int y = Integer.parseInt(parts[1]);
                    int z = Integer.parseInt(parts[2]);
                    float yaw = Float.parseFloat(parts[3]);
                    float pitch = Float.parseFloat(parts[4]);
                    long lockedAt = Long.parseLong(parts[5]);
                    long lastHome = Long.parseLong(parts[6]);
                    String label = parts.length >= 8 ? parts[7] : "Homestead";
                    HOMESTEADS.put(id, new Homestead(x, y, z, yaw, pitch, label, lockedAt, lastHome));
                } catch (Exception e) {
                    LOGGER.warn("Skipping invalid homestead entry for {}: {}", key, e.toString());
                }
            }
            LOGGER.info("Loaded {} homestead(s) from {}", HOMESTEADS.size(), file.getFileName());
        } catch (IOException | RuntimeException e) {
            homesteadsUnreadable = true;
            LOGGER.error("Could not read {}. New homesteads won't be saved until it is fixed; the file is left alone.", file, e);
        }
    }

    static void saveHomesteads() {
        Path file = homesteadFile;
        if (file == null || homesteadsUnreadable) {
            return;
        }
        Properties props = new Properties();
        for (Map.Entry<UUID, Homestead> entry : HOMESTEADS.entrySet()) {
            Homestead h = entry.getValue();
            String safeLabel = h.label.replace("|", " ").trim();
            props.setProperty(
                    entry.getKey().toString(),
                    h.x + "|" + h.y + "|" + h.z + "|" + h.yaw + "|" + h.pitch + "|" + h.lockedAtMs + "|" + h.lastHomeMs + "|" + safeLabel
            );
        }
        SCOUTS_USED.forEach((id, used) -> props.setProperty(SCOUTS_KEY + id, String.valueOf(used)));
        LAST_RESET_MS.forEach((id, at) -> props.setProperty(RESET_KEY + id, String.valueOf(at)));
        if (arrival != null) {
            props.setProperty(ARRIVAL_KEY, arrival.getX() + "," + arrival.getY() + "," + arrival.getZ());
        }
        Guide.OFF.forEach(id -> props.setProperty(GUIDE_KEY + id, "true"));
        // Write beside it, then swap, so a crash can't leave half a file.
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        try {
            try (OutputStream out = Files.newOutputStream(tmp)) {
                props.store(out, "Earth Warp Bridge homesteads (server-side)");
            }
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            LOGGER.warn("Failed to save homesteads to {}: {}", file, e.toString());
        }
    }

    static EarthGenerator getEarthGenerator(MinecraftServer server) {
        ServerLevel earthLevel = server.getLevel(Cubic.LEVEL);
        if (earthLevel == null) {
            return null;
        }
        CubeWorld cubes = CubicLevel.of(earthLevel);
        if (cubes instanceof ServerCubeWorld serverCubes && serverCubes.generator() instanceof EarthGenerator gen) {
            return gen;
        }
        return null;
    }

    private static Optional<ResolvedSpot> resolveBest(String raw) {
        String q = raw.trim();
        if (q.isEmpty()) {
            return Optional.empty();
        }

        // 1. Direct latitude / longitude
        Matcher m = LAT_LON.matcher(q);
        if (m.matches()) {
            try {
                double lat = Double.parseDouble(m.group(1));
                double lon = Double.parseDouble(m.group(2));
                if (lat >= -85.0 && lat <= 85.0 && lon >= -180.0 && lon <= 180.0) {
                    String label = String.format(Locale.US, "%.4f, %.4f", lat, lon);
                    return Optional.of(new ResolvedSpot(label, lat, lon));
                }
            } catch (NumberFormatException ignored) {
            }
        }

        String norm = normalize(q);

        // 2. Exact curated landmark match (e.g. "Yosemite", "Matterhorn", "Mount Fuji")
        for (EarthPlaces.Place p : EarthPlaces.all()) {
            if (normalize(p.id()).equals(norm) || normalize(p.name()).equals(norm)) {
                return Optional.of(new ResolvedSpot(p.label(), p.latitude(), p.longitude()));
            }
        }

        // 3. Exact country match (e.g. "Italy", "Switzerland", "Japan") so "Italy" doesn't match "Italy, Texas"
        Optional<EarthCountries.Country> country = EarthCountries.find(q);
        if (country.isPresent()) {
            EarthCountries.Country c = country.get();
            double midLat = (c.south() + c.north()) * 0.5;
            double midLon = (c.west() + c.east()) * 0.5;
            EarthTowns.Town near = EarthTowns.nearest(midLat, midLon, 500.0);
            if (near != null) {
                return Optional.of(new ResolvedSpot(near.label() + " (" + c.name() + ")", near.latitude(), near.longitude()));
            }
            return Optional.of(new ResolvedSpot(c.name(), midLat, midLon));
        }

        // 4. Towns, cities, and natural features (mountains, peaks, valleys)
        List<EarthTowns.Town> towns = EarthTowns.search(q, 5);
        if (!towns.isEmpty()) {
            EarthTowns.Town best = towns.get(0);
            return Optional.of(new ResolvedSpot(best.label(), best.latitude(), best.longitude()));
        }

        // 5. Substring landmark match (e.g. "Dolomites", "Canadian Rockies")
        Optional<EarthPlaces.Place> place = EarthPlaces.find(q);
        if (place.isPresent()) {
            EarthPlaces.Place p = place.get();
            return Optional.of(new ResolvedSpot(p.label(), p.latitude(), p.longitude()));
        }

        return Optional.empty();
    }

    private static List<ResolvedSpot> findMatches(String raw, int limit) {
        List<ResolvedSpot> out = new ArrayList<>();
        String q = raw.trim();
        if (q.isEmpty()) {
            return out;
        }
        String norm = normalize(q);

        for (EarthPlaces.Place p : EarthPlaces.all()) {
            if (normalize(p.label()).contains(norm) || normalize(p.id()).contains(norm)) {
                out.add(new ResolvedSpot(p.label(), p.latitude(), p.longitude()));
                if (out.size() >= limit) {
                    return out;
                }
            }
        }

        Optional<EarthCountries.Country> country = EarthCountries.find(q);
        if (country.isPresent() && out.size() < limit) {
            EarthCountries.Country c = country.get();
            double midLat = (c.south() + c.north()) * 0.5;
            double midLon = (c.west() + c.east()) * 0.5;
            EarthTowns.Town near = EarthTowns.nearest(midLat, midLon, 500.0);
            if (near != null) {
                out.add(new ResolvedSpot(c.name() + " -> " + near.label(), near.latitude(), near.longitude()));
            } else {
                out.add(new ResolvedSpot(c.name(), midLat, midLon));
            }
        }

        for (EarthTowns.Town t : EarthTowns.search(q, limit)) {
            if (out.size() >= limit) {
                break;
            }
            out.add(new ResolvedSpot(t.label(), t.latitude(), t.longitude()));
        }
        return out;
    }

    private static String normalize(String s) {
        return s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }
}
