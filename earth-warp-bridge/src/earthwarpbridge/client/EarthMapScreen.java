package earthwarpbridge.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import earthwarpbridge.EarthWarpBridge;
import earthwarpbridge.client.EarthMapClient.Here;
import earthwarpbridge.client.SatelliteTiles.Key;
import io.earthplatform.minecraft.cubic.play.EarthPlaces;
import io.earthplatform.minecraft.cubic.play.EarthTowns;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/**
 * A satellite map to drag, zoom and search, with names and landmarks on it. Dropping a pin offers the trips the player can already make:
 * the buttons run /homestead scout and /warpcourse, so the server decides what is allowed.
 */
final class EarthMapScreen extends Screen {
    private static final double MIN_ZOOM = 1.5;
    private static final double MAX_ZOOM = 19;
    /** /homestead scout and /warpcourse accept latitudes up to here. */
    private static final double MAX_LAT = 85;
    private static final int BAR = 46;
    private static final int TOP = 26;
    private static final int ROW = 14;
    private static final int BRASS = 0xFFD9A441;
    private static final int PANEL = 0xE0181410;
    private static final int TEXT = 0xFFF4E9D2;
    private static final int DIM = 0xFFB9AB8E;
    /** The name layer stops at level 14, so past here its letters would be huge. Landmarks take over. */
    private static final double NAMES_UNTIL = 15.5;
    private static final double LANDMARKS_FROM = 12;
    private static final int LANDMARKS_SHOWN = 60;
    private static final int LANDMARKS_KEPT = 4000;
    private static final String NAME_CREDIT = "Names \u00A9 OpenStreetMap contributors, EOX, MapServer | Landmarks: Wikipedia";
    /** Kept while the game runs, so the map opens the way it was left. */
    private static boolean showNames = true;

    private record Spot(String label, double lat, double lon) {
    }

    /** A camera move from one place to another, rising on the way so the trip reads as travel. */
    private record Flight(double x0, double y0, double z0, double dx, double y1, double z1, double rise, long start, long ms) {
    }

    /** A landmark as drawn this frame. The width is 0 when there was no room for its name. */
    private record Drawn(PlaceLookup.Place place, double x, double y, int nameWidth) {
        boolean at(double mx, double my) {
            return Math.abs(mx - x) <= 4 && Math.abs(my - y) <= 4
                    || nameWidth > 0 && mx >= x && mx <= x + 6 + nameWidth && Math.abs(my - y) <= 5;
        }
    }

    /** Somewhere landmarks were already looked up. They need looking up again this far away. */
    private record Asked(double lat, double lon, double km) {
    }

    private final Supplier<Here> where;
    private SatelliteTiles tiles;
    private SatelliteTiles names;
    private List<PlaceLookup.Place> landmarks = List.of();
    private final List<Asked> asked = new ArrayList<>();
    private List<Drawn> drawn = List.of();
    private boolean askingLandmarks;
    private long nextAsk;
    private double restX;
    private double restY;
    private long restSince;
    /** The middle of the view, as a fraction of the whole map from its top left corner. */
    private double cx;
    private double cy;
    private double zoom;
    private double wantedZoom;
    private double anchorX;
    private double anchorY;
    private Flight flight;
    /** Set while the opening flight waits for the first picture, so it doesn't start over empty blue. */
    private boolean arriving;
    private final long openedAt = Util.getMillis();
    private boolean pressed;
    private boolean moved;
    private double pressX;
    private double pressY;
    private double glideX;
    private double glideY;
    private long lastFrame;
    private long lastDrag;
    private Spot pin;
    private long pinnedAt;
    private int lookup;
    private EditBox search;
    private List<Spot> results = List.of();
    private String typed = "";
    /** The last row under the search box, which looks beyond Earth Platform's own places. Null when there is none. */
    private String more;
    private boolean searchingEverywhere;
    private boolean fromEverywhere;
    private final List<Button> pinButtons = new ArrayList<>();

    EarthMapScreen(Supplier<Here> where) {
        super(Component.literal("Satellite map"));
        this.where = where;
        Here here = where.get();
        cx = here == null ? 0.5 : mapX(here.lon());
        cy = here == null ? 0.4 : mapY(here.lat());
        zoom = wantedZoom = 4;
        arriving = here != null;
    }

    @Override
    protected void init() {
        if (tiles == null) {
            tiles = new SatelliteTiles(false);
            names = new SatelliteTiles(true);
        }
        int w = Math.min(200, width - 190);
        search = new EditBox(font, 6, 5, w, 16, Component.literal("Search"));
        search.setHint(Component.literal("Search a town, mountain or landmark"));
        search.setMaxLength(60);
        search.setValue(typed);
        search.setResponder(this::searchFor);
        addRenderableWidget(search);
        addRenderableWidget(Button.builder(Component.literal("Where am I?"), b -> goHere())
                .bounds(width - 172, 4, 80, 18).tooltip(Tooltip.create(Component.literal("Fly back to where you are"))).build());
        addRenderableWidget(Button.builder(Component.literal("Surprise me"), b -> surprise())
                .bounds(width - 88, 4, 82, 18).tooltip(Tooltip.create(Component.literal("Fly the map to a famous place"))).build());
        addRenderableWidget(Button.builder(namesLabel(), b -> {
            showNames = !showNames;
            b.setMessage(namesLabel());
        }).bounds(width - 76, TOP + 5, 70, 18).tooltip(Tooltip.create(Component.literal("Show names and landmarks. Landmarks appear when you zoom in"))).build());

        pinButtons.clear();
        int y = height - 23;
        int bw = Math.min(104, (width - 12 - 12) / 4);
        int x = width - 6 - (bw + 4) * 4 + 4;
        pinButton("Scout here", "Travel there to look around, if you haven't set a home yet", x, y, bw, () -> run("homestead scout"));
        pinButton("Set ship course", "Point your airship's Rift Drive there. Be aboard it first", x + (bw + 4), y, bw, () -> run("warpcourse"));
        pinButton("Copy", "Copy the coordinates to share them", x + (bw + 4) * 2, y, bw, () -> minecraft.keyboardHandler.setClipboard(coords(pin.lat, pin.lon)));
        pinButton("Google Maps", "See it in your browser, usually sharper", x + (bw + 4) * 3, y, bw,
                () -> ConfirmLinkScreen.confirmLinkNow(this, EarthWarpBridge.satelliteUrl(pin.lat, pin.lon)));
        showPinButtons();
    }

    private static Component namesLabel() {
        return Component.literal(showNames ? "Names: on" : "Names: off");
    }

    private void pinButton(String label, String tip, int x, int y, int w, Runnable action) {
        pinButtons.add(addRenderableWidget(Button.builder(Component.literal(label), b -> action.run())
                .bounds(x, y, w, 18).tooltip(Tooltip.create(Component.literal(tip))).build()));
    }

    private void showPinButtons() {
        pinButtons.forEach(b -> b.visible = pin != null);
    }

    private void run(String command) {
        String full = command + " " + coords(pin.lat, pin.lon);
        onClose();
        if (minecraft.player != null) {
            minecraft.player.connection.sendCommand(full);
        }
    }

    private static String coords(double lat, double lon) {
        return String.format(Locale.US, "%.5f, %.5f", lat, lon);
    }

    // --- Map maths -------------------------------------------------------------------------------------------------

    private static double mapX(double lon) {
        return (lon + 180) / 360;
    }

    private static double mapY(double lat) {
        double r = Math.toRadians(Mth.clamp(lat, -85.05, 85.05));
        return (1 - Math.log(Math.tan(r) + 1 / Math.cos(r)) / Math.PI) / 2;
    }

    private static double lon(double x) {
        return (x - Math.floor(x)) * 360 - 180;
    }

    private static double lat(double y) {
        return Math.toDegrees(Math.atan(Math.sinh(Math.PI * (1 - 2 * y))));
    }

    /** The whole map's width in GUI pixels. Divided by the GUI scale, so pictures show at their own resolution. */
    private double scale() {
        return SatelliteTiles.SIZE * Math.pow(2, zoom) / minecraft.getWindow().getGuiScale();
    }

    private double toScreenX(double mx) {
        double d = mx - cx;
        return width / 2.0 + (d - Math.rint(d)) * scale();
    }

    private double toScreenY(double my) {
        return height / 2.0 + (my - cy) * scale();
    }

    /** The picture under the middle of the view. */
    private Key tileAt(int level) {
        int n = 1 << level;
        return new Key(level, Math.min(n - 1, (int) (cx * n)), Math.min(n - 1, (int) (cy * n)));
    }

    private void clampCentre() {
        cx -= Math.floor(cx);
        double half = Math.min(0.5, height / 2.0 / scale());
        cy = Mth.clamp(cy, half, 1 - half);
    }

    private boolean overMap(double x, double y) {
        return y > TOP && y < height - (pin == null ? 14 : BAR) && !overResults(x, y);
    }

    private boolean overResults(double x, double y) {
        return rows() > 0 && x >= search.getX() && x < search.getX() + search.getWidth()
                && y >= TOP - 2 && y < TOP - 2 + rows() * ROW;
    }

    private int rows() {
        return results.size() + (more == null ? 0 : 1);
    }

    private void closeResults() {
        results = List.of();
        more = null;
    }

    // --- Moving around --------------------------------------------------------------------------------------------

    private void flyTo(double lat, double lon, double toZoom) {
        double dx = mapX(lon) - cx;
        dx -= Math.rint(dx);
        double y1 = mapY(lat);
        double far = Math.hypot(dx, y1 - cy);
        // Rise until the trip is about a screen wide
        double overview = far < 1e-9 ? 99 : Math.log(3 / far) / Math.log(2);
        double rise = Math.max(0, Math.min(zoom, toZoom) - Math.max(MIN_ZOOM, overview));
        long ms = (long) Mth.clamp(700 + 130 * (rise + Math.abs(toZoom - zoom)), 700, 2600);
        flight = new Flight(cx, cy, zoom, dx, y1, toZoom, rise, Util.getMillis(), ms);
        glideX = glideY = 0;
        arriving = false;
    }

    private void goHere() {
        Here here = where.get();
        if (here != null) {
            flyTo(here.lat(), here.lon(), Math.max(14, zoom));
        }
    }

    private void surprise() {
        List<EarthPlaces.Place> all = EarthPlaces.all();
        EarthPlaces.Place p = all.get((int) (Math.random() * all.size()));
        choose(new Spot(p.label(), p.latitude(), p.longitude()));
    }

    private void choose(Spot s) {
        setPin(s);
        flyTo(s.lat, s.lon, 13.5);
    }

    private void setPin(Spot s) {
        pin = s;
        pinnedAt = Util.getMillis();
        lookup++;
        showPinButtons();
    }

    private void dropPin(double lat, double lon) {
        setPin(new Spot("Looking up...", lat, lon));
        int asked = lookup;
        CompletableFuture.supplyAsync(() -> EarthWarpBridge.nearTown(lat, lon), Util.backgroundExecutor())
                .exceptionally(e -> "Unnamed spot")
                .thenAcceptAsync(name -> {
                    if (asked == lookup) {
                        pin = new Spot(name, lat, lon);
                    }
                }, minecraft);
    }

    private void animate() {
        long now = Util.getMillis();
        double dt = lastFrame == 0 ? 0 : Math.min(0.1, (now - lastFrame) / 1000.0);
        lastFrame = now;
        if (arriving && (now - openedAt > 2000 || tiles.get(tileAt(4)) != null)) {
            arriving = false;
            flyTo(lat(cy), lon(cx), 14);
        }
        if (flight != null) {
            Flight f = flight;
            double t = Math.min(1, (now - f.start) / (double) f.ms);
            double ease = t * t * t * (t * (t * 6 - 15) + 10);
            zoom = Mth.lerp(ease, f.z0, f.z1) - f.rise * Math.pow(Math.sin(Math.PI * ease), 0.8);
            cx = f.x0 + f.dx * ease;
            cy = Mth.lerp(ease, f.y0, f.y1);
            wantedZoom = zoom;
            if (t >= 1) {
                zoom = wantedZoom = f.z1;
                flight = null;
            }
        } else {
            if (Math.abs(wantedZoom - zoom) > 0.001) {
                double beforeX = (anchorX - width / 2.0) / scale();
                double beforeY = (anchorY - height / 2.0) / scale();
                zoom += (wantedZoom - zoom) * (1 - Math.exp(-14 * dt));
                cx += beforeX - (anchorX - width / 2.0) / scale();
                cy += beforeY - (anchorY - height / 2.0) / scale();
            }
            if (!pressed && Math.hypot(glideX, glideY) > 4) {
                cx -= glideX * dt / scale();
                cy -= glideY * dt / scale();
                double slow = Math.exp(-5 * dt);
                glideX *= slow;
                glideY *= slow;
            }
        }
        clampCentre();
    }

    // --- Drawing -------------------------------------------------------------------------------------------------

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partial) {
        // The map covers the whole screen, so the blurred world behind it isn't needed.
        animate();
        tiles.update();
        g.fill(0, 0, width, height, 0xFF0A1426);
        g.flush();
        drawTiles(tiles, Mth.clamp((int) Math.round(zoom), 0, SatelliteTiles.maxLevel(lat(cy), lon(cx))), g);
        if (showNames) {
            names.update();
            if (zoom < NAMES_UNTIL) {
                // On very sharp screens, one level wider keeps the letters readable
                int wider = minecraft.getWindow().getGuiScale() >= 6 ? 1 : 0;
                drawTiles(names, Mth.clamp((int) Math.round(zoom) - wider, 0, SatelliteTiles.NAMES_MAX), g);
            }
        }
        askForLandmarks();
        drawLandmarks(g, mouseX, mouseY);
        // Text sits slightly in front, so without this the landmarks' names show through the panels and buttons
        g.flush();
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        drawMarkers(g);

        g.fill(0, 0, width, TOP, PANEL);
        g.fill(0, TOP, width, TOP + 1, BRASS);
        int bottom = pin == null ? 14 : BAR;
        g.fill(0, height - bottom, width, height, PANEL);
        g.fill(0, height - bottom - 1, width, height - bottom, BRASS);
        if (pin == null) {
            String hint = showNames && zoom < LANDMARKS_FROM ? "Zoom in for landmarks" : "Click the map to drop a pin";
            if (font.width(hint) + font.width(credit()) + 24 < width) {
                g.drawString(font, hint, 6, height - 11, DIM);
            }
            g.drawString(font, credit(), width - 6 - font.width(credit()), height - 11, DIM);
        } else {
            Here here = where.get();
            String away = here == null ? "" : String.format(Locale.US, "%,.1f km from you", EarthWarpBridge.kmBetween(here.lat(), here.lon(), pin.lat, pin.lon));
            g.drawString(font, away, width - 6 - font.width(away), height - BAR + 6, DIM);
            g.drawString(font, font.plainSubstrByWidth(pin.label, width - 24 - font.width(away)), 6, height - BAR + 6, TEXT);
            String at = coords(pin.lat, pin.lon);
            if (font.width(at) < pinButtons.get(0).getX() - 12) {
                g.drawString(font, at, 6, height - 18, DIM);
            }
        }
        // Credits that don't fit in the bottom bar go above it. In a small window they reach the scale bar, so lift that.
        int lift = 0;
        List<String> above = new ArrayList<>();
        if (pin != null) {
            above.add(credit());
        }
        if (showNames) {
            above.add(NAME_CREDIT);
        }
        for (int i = 0; i < above.size(); i++) {
            int w = font.width(above.get(i));
            int y = height - bottom - 13 - 12 * i;
            g.fill(width - 8 - w, y, width, y + 12, 0xA0181410);
            g.drawString(font, above.get(i), width - 5 - w, y + 2, DIM);
            if (w + 120 > width) {
                lift = 2 + 12 * (i + 1);
            }
        }
        drawScaleBar(g, height - bottom - 8 - lift);
    }

    private static String credit() {
        return "EOxCloudless by EOX (modified Copernicus Sentinel data 2016 & 2017) | USDA, USGS";
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        super.render(g, mouseX, mouseY, partial);
        if (rows() > 0) {
            g.pose().pushPose();
            g.pose().translate(0, 0, 300);
            int x = search.getX();
            int y = TOP - 2;
            int w = search.getWidth();
            g.fill(x - 1, y - 1, x + w + 1, y + rows() * ROW + 1, BRASS);
            for (int i = 0; i < rows(); i++) {
                int ry = y + i * ROW;
                boolean over = mouseX >= x && mouseX < x + w && mouseY >= ry && mouseY < ry + ROW;
                g.fill(x, ry, x + w, ry + ROW, over ? 0xFF4A3B22 : 0xFF181410);
                boolean last = i == results.size();
                g.drawString(font, font.plainSubstrByWidth(last ? more : results.get(i).label, w - 8), x + 4, ry + 3, last ? BRASS : TEXT);
            }
            g.pose().popPose();
        } else if (tiles.unreachable()) {
            g.drawCenteredString(font, "Can't reach the satellite pictures. Trying again...", width / 2, TOP + 8, 0xFFFFB080);
        }
        PlaceLookup.Place over = pressed ? null : landmarkAt(mouseX, mouseY);
        if (over != null && getChildAt(mouseX, mouseY).isEmpty()) {
            g.renderTooltip(font, font.split(Component.literal(over.label()), 220), mouseX, mouseY);
        }
    }

    private void drawTiles(SatelliteTiles tiles, int level, GuiGraphics g) {
        boolean letters = tiles == names;
        int n = 1 << level;
        double size = scale() / n;
        int x0 = (int) Math.floor(cx * n - width / 2.0 / size);
        int x1 = (int) Math.floor(cx * n + width / 2.0 / size);
        int y0 = Math.max(0, (int) Math.floor(cy * n - height / 2.0 / size));
        int y1 = Math.min(n - 1, (int) Math.floor(cy * n + height / 2.0 / size));

        if (!letters) {
            tiles.want(new Key(0, 0, 0));
        }
        List<int[]> order = new ArrayList<>();
        for (int y = y0; y <= y1; y++) {
            for (int x = x0; x <= x1; x++) {
                order.add(new int[]{x, y});
            }
        }
        double mx = cx * n - 0.5;
        double my = cy * n - 0.5;
        order.sort((a, b) -> Double.compare(Math.hypot(a[0] - mx, a[1] - my), Math.hypot(b[0] - mx, b[1] - my)));

        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderColor(1, 1, 1, 1);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        Matrix4f pose = g.pose().last().pose();
        for (int[] at : order) {
            Key key = new Key(level, Math.floorMod(at[0], n), at[1]);
            double sx = width / 2.0 + (at[0] - cx * n) * size;
            double sy = height / 2.0 + (at[1] - cy * n) * size;
            // Until this picture arrives, show the matching part of a wider one.
            Key shown = key;
            ResourceLocation texture = tiles.get(shown);
            if (texture == null) {
                // Ask for a wider picture first: one of them covers many of these.
                if (level >= 3 && !letters) {
                    tiles.want(new Key(level - 3, key.x() >> 3, key.y() >> 3));
                }
                tiles.want(key);
            }
            // Letters from much wider pictures would be huge, so names only go one back.
            while (texture == null && shown.z() > (letters ? Math.max(0, level - 1) : 0)) {
                shown = shown.parent();
                texture = tiles.get(shown);
            }
            if (texture == null) {
                continue;
            }
            int up = level - shown.z();
            float part = 1f / (1 << up);
            float u = (key.x() - (shown.x() << up)) * part;
            float v = (key.y() - (shown.y() << up)) * part;
            quad(pose, texture, (float) sx, (float) sy, (float) (sx + size), (float) (sy + size), u, v, u + part, v + part);
        }
    }

    private static void quad(Matrix4f pose, ResourceLocation texture, float x0, float y0, float x1, float y1, float u0, float v0, float u1, float v1) {
        RenderSystem.setShaderTexture(0, texture);
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        b.addVertex(pose, x0, y0, 0).setUv(u0, v0);
        b.addVertex(pose, x0, y1, 0).setUv(u0, v1);
        b.addVertex(pose, x1, y1, 0).setUv(u1, v1);
        b.addVertex(pose, x1, y0, 0).setUv(u1, v0);
        BufferUploader.drawWithShader(b.buildOrThrow());
    }

    /** Looks up landmarks once the view has come to rest somewhere new. */
    private void askForLandmarks() {
        long now = Util.getMillis();
        if (Math.hypot(cx - restX, cy - restY) * scale() > 1) {
            restX = cx;
            restY = cy;
            restSince = now;
        }
        if (!showNames || zoom < LANDMARKS_FROM || askingLandmarks || flight != null || arriving || pressed
                || now - restSince < 350 || now < nextAsk) {
            return;
        }
        double lat = lat(cy);
        double lon = lon(cx);
        for (Asked a : asked) {
            if (PlaceLookup.roughKm(a.lat, a.lon, lat, lon) < a.km) {
                return;
            }
        }
        askingLandmarks = true;
        PlaceLookup.landmarks(lat, lon).whenCompleteAsync((found, problem) -> {
            askingLandmarks = false;
            if (problem != null) {
                EarthWarpBridge.LOGGER.debug("Could not look up landmarks: {}", problem.toString());
                nextAsk = Util.getMillis() + 10_000L;
                return;
            }
            nextAsk = Util.getMillis() + 1_000L;
            if (landmarks.size() > LANDMARKS_KEPT) {
                landmarks = List.of();
                asked.clear();
            }
            asked.add(new Asked(lat, lon, Math.max(0.2, found.reachKm() * 0.3)));
            Set<PlaceLookup.Place> all = new LinkedHashSet<>(landmarks);
            all.addAll(found.places());
            List<PlaceLookup.Place> sorted = new ArrayList<>(all);
            sorted.sort(Comparator.comparingDouble(PlaceLookup.Place::weight).reversed());
            landmarks = sorted;
        }, minecraft);
    }

    /** A dot for each landmark in view, best known first, with its name where there is room. */
    private void drawLandmarks(GuiGraphics g, int mouseX, int mouseY) {
        List<Drawn> out = new ArrayList<>();
        // Stop above the credits
        int bottom = height - (pin == null ? 14 + 13 : BAR + 25) - 7;
        if (showNames && zoom >= LANDMARKS_FROM) {
            for (PlaceLookup.Place p : landmarks) {
                double x = toScreenX(mapX(p.lon()));
                double y = toScreenY(mapY(p.lat()));
                if (x < 0 || x > width || y < TOP + 6 || y > bottom) {
                    continue;
                }
                int w = font.width(p.name());
                boolean room = true;
                boolean covered = false;
                for (Drawn d : out) {
                    covered |= x > d.x - 6 && x < d.x + 6 + (d.nameWidth == 0 ? 0 : d.nameWidth + 6) && Math.abs(d.y - y) < 8;
                    room &= Math.abs(d.y - y) > 10 || x > d.x + 10 + d.nameWidth || x + 10 + w < d.x - 4;
                }
                if (covered) {
                    continue;
                }
                out.add(new Drawn(p, x, y, room ? w : 0));
                if (out.size() >= LANDMARKS_SHOWN) {
                    break;
                }
            }
        }
        drawn = out;
        PlaceLookup.Place over = landmarkAt(mouseX, mouseY);
        for (Drawn d : out) {
            int colour = d.place == over ? 0xFFFFFFFF : 0xFFFFD873;
            g.pose().pushPose();
            g.pose().translate(d.x, d.y, 0);
            g.fill(-3, -3, 3, 3, 0xFF2A1A10);
            g.fill(-2, -2, 2, 2, colour);
            if (d.nameWidth > 0) {
                g.fill(4, -6, 8 + d.nameWidth, 6, 0xA0181410);
                g.drawString(font, d.place.name(), 6, -4, colour);
            }
            g.pose().popPose();
        }
    }

    private PlaceLookup.Place landmarkAt(double x, double y) {
        if (overMap(x, y)) {
            for (Drawn d : drawn) {
                if (d.at(x, y)) {
                    return d.place;
                }
            }
        }
        return null;
    }

    private void drawMarkers(GuiGraphics g) {
        Here here = where.get();
        if (here != null) {
            double x = toScreenX(mapX(here.lon()));
            double y = toScreenY(mapY(here.lat()));
            double beat = Util.getMillis() % 1800 / 1800.0;
            int alpha = (int) (160 * (1 - beat));
            if (alpha > 8) {
                ring(g, x, y, 6 + 14 * beat, alpha << 24 | 0x5CC8FF);
            }
            PoseStack pose = g.pose();
            pose.pushPose();
            pose.translate(x, y, 0);
            pose.mulPose(Axis.ZP.rotationDegrees((float) here.heading()));
            arrow(g, 9, 0xFF10202C);
            arrow(g, 7, 0xFF5CC8FF);
            pose.popPose();
        }
        if (pin != null) {
            double x = toScreenX(mapX(pin.lon));
            double y = toScreenY(mapY(pin.lat));
            double t = Math.min(1, (Util.getMillis() - pinnedAt) / 260.0);
            double drop = (1 - t) * (1 - t) * 40;
            PoseStack pose = g.pose();
            pose.pushPose();
            pose.translate(x, y - drop, 0);
            g.fill(-1, -9, 1, 0, 0xFF2A1A10);
            g.fill(-5, -18, 5, -8, 0xFF2A1A10);
            g.fill(-4, -17, 4, -9, 0xFFE0482E);
            g.fill(-2, -15, 2, -11, 0xFFFFE9C8);
            pose.popPose();
        }
    }

    /** Points up; the caller turns it. Rows of a triangle with a notch in the back. */
    private static void arrow(GuiGraphics g, int r, int colour) {
        for (int y = -r; y < r; y++) {
            int half = (y + r + 1) * r / (2 * r);
            int notch = Math.max(0, y - r / 3);
            g.fill(-half, y, -notch, y + 1, colour);
            g.fill(notch, y, half, y + 1, colour);
            if (notch == 0) {
                g.fill(-1, y, 1, y + 1, colour);
            }
        }
    }

    private static void ring(GuiGraphics g, double x, double y, double r, int colour) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        for (int i = 0; i < 48; i++) {
            double a = i / 48.0 * Math.PI * 2;
            int px = (int) Math.round(Math.cos(a) * r);
            int py = (int) Math.round(Math.sin(a) * r);
            g.fill(px, py, px + 1, py + 1, colour);
        }
        g.pose().popPose();
    }

    private void drawScaleBar(GuiGraphics g, int y) {
        double metresPerPixel = 40_075_016.7 * Math.cos(Math.toRadians(lat(cy))) / scale();
        double room = metresPerPixel * 90;
        double step = Math.pow(10, Math.floor(Math.log10(room)));
        step *= room / step >= 5 ? 5 : room / step >= 2 ? 2 : 1;
        int w = (int) Math.round(step / metresPerPixel);
        String label = step >= 1000 ? String.format(Locale.US, "%,.0f km", step / 1000) : String.format(Locale.US, "%.0f m", step);
        g.fill(6, y - 1, 8 + w, y + 3, 0xC0000000);
        g.fill(7, y, 7 + w, y + 2, 0xFFFFFFFF);
        g.drawString(font, label, 7, y - 11, 0xFFFFFFFF);
    }

    // --- Input ---------------------------------------------------------------------------------------------------

    private void searchFor(String text) {
        typed = text;
        searchingEverywhere = false;
        fromEverywhere = false;
        String q = text.trim();
        if (q.length() < 2) {
            closeResults();
            return;
        }
        more = "Search everywhere for \"" + q + "\"";
        CompletableFuture.supplyAsync(() -> EarthWarpBridge.findPlaces(q, 8), Util.backgroundExecutor())
                .exceptionally(e -> List.of())
                .thenAcceptAsync(found -> {
                    if (text.equals(typed) && !fromEverywhere) {
                        results = found.stream().map(p -> new Spot(p.label(), p.lat(), p.lon())).toList();
                    }
                }, minecraft);
    }

    /** Only when asked, not on every letter: these are free services that many people share. */
    private void searchEverywhere() {
        String text = typed;
        if (searchingEverywhere || fromEverywhere || text.trim().length() < 2) {
            return;
        }
        searchingEverywhere = true;
        more = "Searching everywhere...";
        PlaceLookup.search(text.trim()).whenCompleteAsync((found, problem) -> {
            if (!searchingEverywhere || !text.equals(typed)) {
                return;
            }
            searchingEverywhere = false;
            if (problem != null) {
                EarthWarpBridge.LOGGER.debug("Could not search everywhere: {}", problem.toString());
                more = "Can't reach the search. Click to try again";
                return;
            }
            fromEverywhere = true;
            results = found.stream().filter(p -> Math.abs(p.lat()) <= MAX_LAT)
                    .map(p -> new Spot(p.label(), p.lat(), p.lon())).toList();
            more = results.isEmpty() ? "Nothing found" : null;
        }, minecraft);
    }

    private void pick(Spot s) {
        search.setValue("");
        closeResults();
        setFocused(null);
        choose(s);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (overResults(x, y)) {
            int row = Mth.clamp((int) ((y - (TOP - 2)) / ROW), 0, rows() - 1);
            if (row < results.size()) {
                pick(results.get(row));
            } else {
                searchEverywhere();
            }
            return true;
        }
        if (super.mouseClicked(x, y, button)) {
            return true;
        }
        setFocused(null);
        closeResults();
        searchingEverywhere = false;
        fromEverywhere = false;
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && overMap(x, y)) {
            pressed = true;
            moved = false;
            pressX = x;
            pressY = y;
            flight = null;
            arriving = false;
            wantedZoom = zoom;
            glideX = glideY = 0;
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (!pressed) {
            return super.mouseDragged(x, y, button, dx, dy);
        }
        if (!moved && Math.hypot(x - pressX, y - pressY) < 3) {
            return true;
        }
        moved = true;
        cx -= dx / scale();
        cy -= dy / scale();
        glideX = glideX * 0.6 + dx * 60 * 0.4;
        glideY = glideY * 0.6 + dy * 60 * 0.4;
        lastDrag = Util.getMillis();
        clampCentre();
        return true;
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        if (pressed && button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            pressed = false;
            if (Util.getMillis() - lastDrag > 80) {
                glideX = glideY = 0;
            }
            PlaceLookup.Place landmark = moved ? null : landmarkAt(x, y);
            if (landmark != null && Math.abs(landmark.lat()) <= MAX_LAT) {
                setPin(new Spot(landmark.label(), landmark.lat(), landmark.lon()));
            } else if (!moved) {
                double lat = lat(cy + (y - height / 2.0) / scale());
                double lon = lon(cx + (x - width / 2.0) / scale());
                if (Math.abs(lat) <= MAX_LAT) {
                    dropPin(lat, lon);
                }
            }
            return true;
        }
        return super.mouseReleased(x, y, button);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        if (!overMap(x, y)) {
            return super.mouseScrolled(x, y, dx, dy);
        }
        flight = null;
        arriving = false;
        anchorX = x;
        anchorY = y;
        wantedZoom = Mth.clamp(wantedZoom + dy * 0.7, MIN_ZOOM, MAX_ZOOM);
        glideX = glideY = 0;
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        boolean typing = getFocused() == search;
        if (typing && (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER)) {
            // A close match here is quicker than looking everywhere
            if (!results.isEmpty() && (fromEverywhere || results.get(0).label.toLowerCase(Locale.ROOT).startsWith(typed.trim().toLowerCase(Locale.ROOT)))) {
                pick(results.get(0));
            } else {
                searchEverywhere();
            }
            return true;
        }
        if (!typing && EarthMapClient.OPEN.matches(key, scan)) {
            onClose();
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void removed() {
        // Also runs when the link question opens on top, and init() then starts a new one.
        if (tiles != null) {
            tiles.close();
            names.close();
            tiles = null;
            names = null;
        }
    }
}
