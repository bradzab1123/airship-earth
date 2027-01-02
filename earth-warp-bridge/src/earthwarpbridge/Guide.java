package earthwarpbridge;

import io.earthplatform.minecraft.cubic.Cubic;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.BossEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Walks a new player from landing to a protected town. The step comes from what the player has actually done, so it
 * can't get out of sync. A bar at the top of the screen shows it until it's done, and chat explains it once.
 */
final class Guide {
    enum Step { LOOK, SETTLE, TOWN, NEWCOMER, PEOPLE, DONE }

    private static final class Shown {
        final ServerPlayer player; // a new object after each death
        final ServerBossEvent bar;
        final Step step;

        Shown(ServerPlayer player, Step step, ServerBossEvent bar) {
            this.player = player;
            this.step = step;
            this.bar = bar;
        }
    }

    /** Players who finished the guide or turned it off. Saved with the homesteads. */
    static final Set<UUID> OFF = ConcurrentHashMap.newKeySet();
    private static final Map<UUID, Shown> SHOWN = new HashMap<>();

    private Guide() {
    }

    static void clear() {
        SHOWN.clear();
    }

    static void forget(UUID id) {
        SHOWN.remove(id);
    }

    static void tick(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (!OFF.contains(player.getUUID())) {
                update(player);
            }
        }
    }

    private static Step step(ServerPlayer player) {
        UUID id = player.getUUID();
        if (!EarthWarpBridge.hasHome(id)) {
            return EarthWarpBridge.scoutsUsed(id) > 0 ? Step.SETTLE : Step.LOOK;
        }
        if (!EarthWarpBridge.TOWNS) {
            return Step.DONE;
        }
        return switch (Towns.standing(player.server, id)) {
            case NONE -> Step.TOWN;
            case NEWCOMER -> Step.NEWCOMER;
            case ALONE -> Step.PEOPLE;
            case TOGETHER -> Step.DONE;
        };
    }

    private static void update(ServerPlayer player) {
        // New players wait in the overworld until their terrain is ready, and chat fades, so wait for the landing.
        if (EarthWarpBridge.getEarthGenerator(player.server) == null || SHOWN.get(player.getUUID()) == null && !player.level().dimension().equals(Cubic.LEVEL)) {
            return;
        }
        EarthWarpBridge.landed(player);
        Step step = step(player);
        Shown shown = SHOWN.get(player.getUUID());
        if (shown != null && shown.step == step && shown.player == player) {
            return;
        }
        hide(player.getUUID());
        if (step == Step.DONE) {
            finish(player);
            return;
        }
        ServerBossEvent bar = new ServerBossEvent(barText(step), BossEvent.BossBarColor.YELLOW, BossEvent.BossBarOverlay.NOTCHED_6);
        bar.setProgress(switch (step) {
            case LOOK -> 0.0f;
            case SETTLE -> 0.25f;
            case TOWN -> 0.5f;
            default -> 0.75f;
        });
        bar.addPlayer(player);
        boolean explained = shown != null && shown.step == step;
        SHOWN.put(player.getUUID(), new Shown(player, step, bar));
        if (!explained) {
            explain(player, step);
        }
    }

    private static void hide(UUID id) {
        Shown shown = SHOWN.remove(id);
        if (shown != null) {
            shown.bar.removeAllPlayers();
        }
    }

    // ---- commands ----

    /** /guide: explain the current step again, and bring the bar back. */
    static int show(ServerPlayer player) {
        if (EarthWarpBridge.getEarthGenerator(player.server) == null) {
            say(player, "The guide only works on Earth worlds.");
            return 0;
        }
        OFF.remove(player.getUUID());
        EarthWarpBridge.saveHomesteads();
        hide(player.getUUID());
        update(player);
        return 1;
    }

    static int off(ServerPlayer player) {
        turnOff(player);
        player.sendSystemMessage(text("Guide off. Bring it back with ").append(run("/guide", "/guide")));
        return 1;
    }

    static int finish(ServerPlayer player) {
        turnOff(player);
        title(player, "You're all set!");
        if (EarthWarpBridge.TOWNS) {
            player.sendSystemMessage(text("Protect more land: ").append(type("/town claim 1", "/town claim 1")).append(text(" where you stand")));
            player.sendSystemMessage(text("Protect a ship: put a Claim Block aboard, use it and press Activate"));
        }
        player.sendSystemMessage(text("Travel by airship: ").append(type("/warpcourse <place>", "/warpcourse ")).append(text(" sets a Rift Drive's course")));
        player.sendSystemMessage(text("Go back home: ").append(run("/home", "/home")).append(text(". Change where it goes: ")).append(type("/homestead move", "/homestead move")));
        if (EarthWarpBridge.TOWNS) {
            player.sendSystemMessage(Component.literal(decayRule()).withStyle(ChatFormatting.YELLOW));
            player.sendSystemMessage(text("More: ").append(run("/town help", "/town help")).append(text(" or ")).append(run("/guide", "/guide")));
        }
        return 1;
    }

    private static void turnOff(ServerPlayer player) {
        OFF.add(player.getUUID());
        hide(player.getUUID());
        EarthWarpBridge.saveHomesteads();
    }

    static String decayRule() {
        return "Stay active: if nobody from your home or town plays for " + Decay.limitText() + ", its land and ships lose protection and anyone can take them.";
    }

    // ---- words ----

    private static Component barText(Step step) {
        return switch (step) {
            case LOOK -> bar("Step 1 of 4: Look around", "/homestead scout <place>");
            case SETTLE -> bar("Step 2 of 4: Make a home", "/homestead set");
            case TOWN -> bar("Step 3 of 4: Start a town", "/town create <name>");
            case NEWCOMER -> bar("Step 4 of 4: Ask your town to trust you", "/town trust");
            default -> bar("Step 4 of 4: Invite people", "/oparties member invite <player>");
        };
    }

    private static Component bar(String step, String command) {
        return Component.literal(step + "  ").withStyle(ChatFormatting.WHITE).append(Component.literal(command).withStyle(ChatFormatting.AQUA));
    }

    private static void explain(ServerPlayer player, Step step) {
        switch (step) {
            case LOOK -> {
                title(player, "Step 1 of 4: Look around");
                player.sendSystemMessage(text("Everyone starts here. Visit places to find where you want to live."));
                if (Explorer.is(player)) {
                    player.sendSystemMessage(text("Double-tap jump to fly. Nothing can hurt you, and you can't build until you have a home."));
                }
                player.sendSystemMessage(text("Go: ").append(type("/homestead scout <place>", "/homestead scout "))
                        .append(text(", like ")).append(type("Paris", "/homestead scout Paris"))
                        .append(text(" or ")).append(type("Tokyo", "/homestead scout Tokyo")));
                player.sendSystemMessage(text("Search: ").append(type("/homestead find <name>", "/homestead find ")));
                if (EarthWarpBridge.TOWNS) {
                    player.sendSystemMessage(text("Other people's towns: ").append(run("/town list", "/town list")));
                }
                String left = EarthWarpBridge.scoutsLeft(player.getUUID());
                String how = (Explorer.is(player) ? "" : "Stand still for 5 seconds to go. ") + (left.isEmpty() ? "" : "You have " + left + ".");
                if (!how.isEmpty()) {
                    player.sendSystemMessage(text(how.trim()));
                }
                player.sendSystemMessage(Component.literal("Map data credits").withStyle(Style.EMPTY.withColor(ChatFormatting.DARK_GRAY).withUnderlined(true)
                        .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/homestead credits"))
                        .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal("Click to see who made the map data")))));
            }
            case SETTLE -> {
                title(player, "Step 2 of 4: Make a home");
                player.sendSystemMessage(text(Explorer.is(player) ? "Like it here? Land, then " : "Like it here? ").append(type("/homestead set <name>", "/homestead set ")));
                player.sendSystemMessage(text("Not yet? Keep looking with ").append(type("/homestead scout <place>", "/homestead scout ")));
                player.sendSystemMessage(text((EarthWarpBridge.TOWNS ? "Your home protects the land around it, about 48 blocks across. " : "") + (Explorer.is(player) ? "Then you play in survival." : "Then scouting ends.") + " You can move it later with /homestead move."));
            }
            case TOWN -> {
                title(player, "Step 3 of 4: Start a town");
                player.sendSystemMessage(text("A town lets friends build with you and protects more land."));
                player.sendSystemMessage(text("Start one: ").append(type("/town create <name>", "/town create ")));
                player.sendSystemMessage(text("Or join one: ").append(run("/town list", "/town list")).append(text(", then ")).append(type("/town join <town>", "/town join ")));
                player.sendSystemMessage(text("Staying on your own? ").append(run("[Finish the guide]", "/guide done")));
                player.sendSystemMessage(Component.literal(decayRule()).withStyle(ChatFormatting.YELLOW));
            }
            case NEWCOMER -> {
                title(player, "Step 4 of 4: Get trusted");
                player.sendSystemMessage(text("You joined as a newcomer, so you can't build on the town's land yet."));
                player.sendSystemMessage(text("Ask its staff to run /town trust " + player.getGameProfile().getName()));
            }
            default -> {
                title(player, "Step 4 of 4: Bring people in");
                player.sendSystemMessage(text("Friends: ").append(type("/oparties member invite <player>", "/oparties member invite ")).append(text(". They can build at once")));
                player.sendSystemMessage(text("Strangers: ").append(type("/town open", "/town open")).append(text(" lets them join, but not build until you trust them")));
                player.sendSystemMessage(text("Be found: ").append(type("/town show", "/town show")).append(text(" puts you on the town list")));
                player.sendSystemMessage(text("Building alone? ").append(run("[Finish the guide]", "/guide done")));
            }
        }
    }

    private static void title(ServerPlayer player, String text) {
        player.sendSystemMessage(Component.literal("=== " + text + " ===").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
    }

    private static void say(ServerPlayer player, String text) {
        player.sendSystemMessage(text(text));
    }

    private static MutableComponent text(String text) {
        return Component.literal(text).withStyle(ChatFormatting.GRAY);
    }

    private static Component type(String label, String command) {
        return link(label, ClickEvent.Action.SUGGEST_COMMAND, command, "Click to put this in your chat box");
    }

    private static Component run(String label, String command) {
        return link(label, ClickEvent.Action.RUN_COMMAND, command, "Click to run " + command);
    }

    private static Component link(String label, ClickEvent.Action action, String command, String hover) {
        return Component.literal(label).withStyle(Style.EMPTY.withColor(ChatFormatting.AQUA)
                .withClickEvent(new ClickEvent(action, command))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(hover))));
    }
}
