package earthwarpbridge.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import earthwarpbridge.EarthWarpBridge;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Stream;

/**
 * Satellite pictures for the map, in standard web map tiles.
 * Sentinel-2 covers the world down to level 14. In the United States, USGS air photos go two levels closer.
 * The same class loads the name layer, see-through pictures that go on top.
 * Everything but the downloads runs on the render thread.
 */
final class SatelliteTiles implements AutoCloseable {
    static final int SIZE = 256;
    static final int WORLD_MAX = 14;
    static final int US_MAX = 16;
    static final int NAMES_MAX = 14;
    private static final int US_FROM = 13;
    private static final int KEEP = 320;
    private static final int READS = 32;
    private static final long TIMEOUT_MS = 6_000L;
    private static final long RETRY_MS = 3_000L;
    /** A download is given up once its picture has been off screen this long, so new ones never queue behind it. */
    private static final long UNSEEN_MS = 250L;
    private static final String WORLD_URL = "https://tiles.maps.eox.at/wmts/1.0.0/s2cloudless_3857/default/g/%d/%d/%d.jpg";
    private static final String US_URL = "https://basemap.nationalmap.gov/arcgis/rest/services/USGSImageryOnly/MapServer/tile/%d/%d/%d";
    private static final String NAMES_URL = "https://tiles.maps.eox.at/wmts/1.0.0/overlay_bright_3857/default/g/%d/%d/%d.png";
    /** South, west, north, east: mainland, Alaska, Hawaii, Puerto Rico. */
    private static final double[][] US = {
            {24.3, -125.0, 49.5, -66.8}, {51.0, -170.0, 71.5, -129.9}, {18.8, -160.4, 22.4, -154.7}, {17.6, -67.4, 18.6, -64.5}};

    record Key(int z, int x, int y) {
        Key parent() {
            return new Key(z - 1, x >> 1, y >> 1);
        }
    }

    private enum Outcome {
        PICTURE,
        NOT_SAVED,
        NOTHING_THERE,
        FAILED
    }

    /** One attempt to get a picture, from disk or by downloading it. */
    private static final class Job {
        final Key key;
        Future<?> task;

        Job(Key key) {
            this.key = key;
        }
    }

    private record Loaded(Job job, Outcome outcome, NativeImage image) {
    }

    private record Tile(ResourceLocation id, DynamicTexture texture) {
    }

    private final boolean names;
    private final int downloads;
    private final long diskLimit;
    private final Path cache;
    private final HttpClient http = HttpClient.newBuilder()
            // Separate connections, so one that stalls doesn't hold up the others
            .version(HttpClient.Version.HTTP_1_1).connectTimeout(Duration.ofMillis(TIMEOUT_MS)).build();
    private final ExecutorService reader = pool(2);
    private final ExecutorService downloader;
    private final Map<Key, Tile> ready = new LinkedHashMap<>(64, 0.75f, true);
    private final Map<Key, Job> reading = new HashMap<>();
    private final Map<Key, Job> downloading = new HashMap<>();
    private final Set<Key> notSaved = new HashSet<>();
    private final Map<Key, Long> seen = new HashMap<>();
    private final Map<Key, Long> failed = new HashMap<>();
    private final ConcurrentLinkedQueue<Loaded> arrived = new ConcurrentLinkedQueue<>();
    private volatile boolean closed;
    private int failuresInARow;

    SatelliteTiles(boolean names) {
        this.names = names;
        downloads = names ? 4 : 8;
        diskLimit = (names ? 64L : 256L) * 1024 * 1024;
        cache = Minecraft.getInstance().gameDirectory.toPath().resolve(names ? "earthwarpbridge-map-names" : "earthwarpbridge-map");
        downloader = pool(downloads);
    }

    private static ExecutorService pool(int threads) {
        return Executors.newFixedThreadPool(threads, r -> {
            Thread t = new Thread(r, "earth-map-tiles");
            t.setDaemon(true);
            return t;
        });
    }

    /** The closest level with pictures at this spot. */
    static int maxLevel(double lat, double lon) {
        return inUs(lat, lon) ? US_MAX : WORLD_MAX;
    }

    private static boolean inUs(double lat, double lon) {
        for (double[] b : US) {
            if (lat >= b[0] && lon >= b[1] && lat <= b[2] && lon <= b[3]) {
                return true;
            }
        }
        return false;
    }

    /** Turns finished pictures into textures, a few per frame so the map stays smooth, and drops stale downloads. */
    void update() {
        long now = Util.getMillis();
        downloading.values().removeIf(job -> {
            boolean stale = now - seen.getOrDefault(job.key, 0L) > UNSEEN_MS;
            if (stale) {
                job.task.cancel(true);
            }
            return stale;
        });
        seen.values().removeIf(at -> now - at > 10_000L);

        for (int i = 0; i < 8; i++) {
            Loaded l = arrived.poll();
            if (l == null) {
                break;
            }
            Key key = l.job.key;
            boolean current = reading.remove(key, l.job) | downloading.remove(key, l.job);
            if (l.outcome != Outcome.PICTURE) {
                if (current) {
                    switch (l.outcome) {
                        case NOT_SAVED -> notSaved.add(key);
                        case NOTHING_THERE -> failed.put(key, Long.MAX_VALUE);
                        default -> {
                            failed.put(key, now + RETRY_MS);
                            failuresInARow++;
                        }
                    }
                }
                continue;
            }
            if (ready.containsKey(key)) {
                l.image.close();
                continue;
            }
            notSaved.remove(key);
            failuresInARow = 0;
            DynamicTexture texture = new DynamicTexture(l.image);
            texture.setFilter(true, false);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath(EarthWarpBridge.MODID,
                    (names ? "map_names/" : "map/") + key.z + "_" + key.x + "_" + key.y);
            Minecraft.getInstance().getTextureManager().register(id, texture);
            ready.put(key, new Tile(id, texture));
        }
        var oldest = ready.entrySet().iterator();
        while (ready.size() > KEEP && oldest.hasNext()) {
            Map.Entry<Key, Tile> e = oldest.next();
            if (e.getKey().z > 2) {
                Minecraft.getInstance().getTextureManager().release(e.getValue().id);
                oldest.remove();
            }
        }
    }

    ResourceLocation get(Key key) {
        Tile t = ready.get(key);
        return t == null ? null : t.id;
    }

    /** Call every frame for each picture on screen, most important first. */
    void want(Key key) {
        long now = Util.getMillis();
        seen.put(key, now);
        if (ready.containsKey(key) || reading.containsKey(key) || downloading.containsKey(key)
                || failed.getOrDefault(key, 0L) > now) {
            return;
        }
        Job job = new Job(key);
        if (!notSaved.contains(key)) {
            if (reading.size() < READS) {
                reading.put(key, job);
                reader.execute(() -> deliver(job, false));
            }
        } else if (downloading.size() < downloads) {
            downloading.put(key, job);
            job.task = downloader.submit(() -> deliver(job, true));
        }
    }

    boolean unreachable() {
        return failuresInARow >= 4;
    }

    private void deliver(Job job, boolean download) {
        Loaded l;
        try {
            l = closed ? new Loaded(job, Outcome.FAILED, null) : load(job, download);
        } catch (InterruptedException | IOException | RuntimeException e) {
            EarthWarpBridge.LOGGER.debug("Map picture {} failed: {}", job.key, e.toString());
            l = new Loaded(job, Outcome.FAILED, null);
        }
        arrived.add(l);
        if (closed) {
            drain();
        }
    }

    private Loaded load(Job job, boolean download) throws IOException, InterruptedException {
        Key k = job.key;
        int n = 1 << k.z;
        double lon = (k.x + 0.5) / n * 360 - 180;
        double lat = Math.toDegrees(Math.atan(Math.sinh(Math.PI * (1 - 2 * (k.y + 0.5) / n))));
        NativeImage image = null;
        if (names) {
            image = download ? download("names", NAMES_URL, k) : saved("names", k);
        } else if (k.z >= US_FROM && inUs(lat, lon)) {
            image = download ? download("us", US_URL, k) : saved("us", k);
        }
        if (!names && image == null && k.z <= WORLD_MAX) {
            image = download ? download("world", WORLD_URL, k) : saved("world", k);
        }
        return new Loaded(job, image != null ? Outcome.PICTURE : download ? Outcome.NOTHING_THERE : Outcome.NOT_SAVED, image);
    }

    private Path file(String source, Key k) {
        return cache.resolve(source).resolve(k.z + "_" + k.x + "_" + k.y + (names ? ".png" : ".jpg"));
    }

    private NativeImage saved(String source, Key k) throws IOException {
        Path file = file(source, k);
        if (!Files.exists(file)) {
            return null;
        }
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(Files.readAllBytes(file)));
        if (image == null) {
            return null;
        }
        Files.setLastModifiedTime(file, FileTime.fromMillis(System.currentTimeMillis()));
        return convert(image);
    }

    /** Null if the source has nothing there. */
    private NativeImage download(String source, String url, Key k) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(String.format(url, k.z, k.y, k.x)))
                .timeout(Duration.ofMillis(TIMEOUT_MS)).header("User-Agent", "EarthWarpBridge-Minecraft-mod").build();
        HttpResponse<byte[]> response = http.send(request, HttpResponse.BodyHandlers.ofByteArray());
        if (response.statusCode() == 404) {
            return null;
        }
        if (response.statusCode() != 200) {
            throw new IOException("HTTP " + response.statusCode());
        }
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(response.body()));
        if (image == null) {
            throw new IOException("Not a picture");
        }
        NativeImage converted = convert(image);
        if (converted != null) {
            save(file(source, k), response.body());
        }
        return converted;
    }

    /** A full or read-only disk only costs the saved copy, not the picture. */
    private static void save(Path file, byte[] body) {
        Path part = null;
        try {
            Files.createDirectories(file.getParent());
            part = Files.createTempFile(file.getParent(), "tile", ".part");
            Files.write(part, body);
            Files.move(part, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            try {
                if (part != null) {
                    Files.deleteIfExists(part);
                }
            } catch (IOException ignored) {
            }
        }
    }

    /** USGS fills everything past the border with pure black, so a picture with much of it isn't used. */
    private NativeImage convert(BufferedImage image) {
        int w = image.getWidth();
        int h = image.getHeight();
        int[] rgb = image.getRGB(0, 0, w, h, null, 0, w);
        if (names) {
            return seeThrough(rgb, w, h);
        }
        int black = 0;
        for (int p : rgb) {
            if ((p & 0xFFFFFF) == 0) {
                black++;
            }
        }
        if (black > rgb.length / 10) {
            return null;
        }
        NativeImage out = new NativeImage(w, h, false);
        for (int i = 0; i < rgb.length; i++) {
            int p = rgb[i];
            out.setPixelRGBA(i % w, i / w, 0xFF000000 | (p & 0xFF) << 16 | p & 0xFF00 | p >> 16 & 0xFF);
        }
        return out;
    }

    private static NativeImage seeThrough(int[] argb, int w, int h) {
        boolean blank = true;
        for (int p : argb) {
            blank &= p >>> 24 == 0;
        }
        if (blank) {
            // Most of the world has no names on it, so don't spend memory there
            return new NativeImage(1, 1, true);
        }
        NativeImage out = new NativeImage(w, h, false);
        for (int i = 0; i < argb.length; i++) {
            int p = argb[i];
            out.setPixelRGBA(i % w, i / w, p & 0xFF00FF00 | (p & 0xFF) << 16 | p >> 16 & 0xFF);
        }
        return out;
    }

    private void drain() {
        Loaded l;
        while ((l = arrived.poll()) != null) {
            if (l.image != null) {
                l.image.close();
            }
        }
    }

    @Override
    public void close() {
        closed = true;
        for (Tile t : ready.values()) {
            Minecraft.getInstance().getTextureManager().release(t.id);
        }
        ready.clear();
        downloader.shutdownNow();
        reader.execute(this::trim);
        reader.shutdown();
        drain();
    }

    /** Keeps the saved pictures under diskLimit by deleting the ones not looked at for longest. */
    private void trim() {
        if (!Files.isDirectory(cache)) {
            return;
        }
        record Saved(Path path, long size, long used) {
        }
        List<Saved> files = new ArrayList<>();
        try (Stream<Path> all = Files.walk(cache)) {
            for (Path p : (Iterable<Path>) all.filter(Files::isRegularFile)::iterator) {
                files.add(new Saved(p, Files.size(p), Files.getLastModifiedTime(p).toMillis()));
            }
            long total = files.stream().mapToLong(Saved::size).sum();
            files.sort(Comparator.comparingLong(Saved::used));
            for (Saved f : files) {
                if (total <= diskLimit) {
                    break;
                }
                Files.deleteIfExists(f.path);
                total -= f.size;
            }
        } catch (IOException | RuntimeException e) {
            EarthWarpBridge.LOGGER.debug("Could not tidy the map's saved pictures", e);
        }
    }
}
