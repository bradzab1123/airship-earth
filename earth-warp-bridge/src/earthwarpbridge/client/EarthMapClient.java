package earthwarpbridge.client;

import com.mojang.blaze3d.platform.InputConstants;
import earthwarpbridge.EarthWarpBridge;
import io.earthplatform.geography.GeoPoint;
import io.earthplatform.geography.globe.GlobeProjection;
import io.earthplatform.minecraft.cubic.Cubic;
import io.earthplatform.minecraft.cubic.client.ClientCubeWorld;
import io.earthplatform.minecraft.cubic.play.client.EarthCompassHud;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;

/** The satellite map's key. Only loaded on players' computers, so servers never see the client classes. */
@Mod(value = EarthWarpBridge.MODID, dist = Dist.CLIENT)
public final class EarthMapClient {
    static final KeyMapping OPEN = new KeyMapping("key.earthwarpbridge.map", InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_J, "key.categories.earthwarpbridge");

    /** Where the player is, and which way they face in degrees clockwise from north. */
    record Here(double lat, double lon, double heading) {
    }

    public EarthMapClient(IEventBus modBus) {
        modBus.addListener((RegisterKeyMappingsEvent e) -> e.register(OPEN));
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> {
            Minecraft mc = Minecraft.getInstance();
            while (OPEN.consumeClick()) {
                if (mc.player != null && mc.screen == null) {
                    open(mc);
                }
            }
        });
    }

    private static void open(Minecraft mc) {
        if (EarthCompassHud.inRound()) {
            say(mc, "No satellite map during a Where on Earth round.");
        } else if (here() == null) {
            say(mc, "You're not on Earth right now.");
        } else {
            mc.setScreen(new EarthMapScreen(EarthMapClient::here));
        }
    }

    private static void say(Minecraft mc, String text) {
        mc.player.displayClientMessage(Component.literal(text).withStyle(ChatFormatting.RED), true);
    }

    /** Null when the player isn't on Earth. */
    static Here here() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || !mc.level.dimension().equals(Cubic.LEVEL)) {
            return null;
        }
        ClientCubeWorld world = ClientCubeWorld.current();
        GlobeProjection grid = world == null ? null : world.earthProjection();
        if (grid == null) {
            return null;
        }
        double x = mc.player.getX();
        double z = mc.player.getZ();
        GeoPoint at = grid.tryGeographic(x, z);
        if (at == null) {
            return null;
        }
        // North isn't always -Z, depending on the world's projection, so look at a point just ahead.
        double yaw = Math.toRadians(mc.player.getYRot());
        GeoPoint ahead = grid.tryGeographic(x - Math.sin(yaw) * 50, z + Math.cos(yaw) * 50);
        double heading = ahead == null ? 0 : Math.toDegrees(Math.atan2(
                Mth.wrapDegrees(ahead.longitude() - at.longitude()) * Math.cos(Math.toRadians(at.latitude())),
                ahead.latitude() - at.latitude()));
        return new Here(at.latitude(), at.longitude(), heading);
    }
}
