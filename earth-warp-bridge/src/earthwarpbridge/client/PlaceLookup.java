package earthwarpbridge.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Pattern;

/** Finds places Earth Platform has no name for: landmarks from Wikipedia, and anything on OpenStreetMap through Photon. */
final class PlaceLookup {
    /** The furthest Wikipedia looks around a point. */
    static final double REACH_KM = 10;
    private static final int MOST_LANDMARKS = 500;
    private static final int MOST_FOUND = 9;
    private static final String WIKIPEDIA = "https://en.wikipedia.org/w/api.php?action=query&format=json&formatversion=2&redirects=1";
    private static final String PHOTON = "https://photon.komoot.io/api/?lang=en&limit=20"
            + "&osm_tag=!highway&osm_tag=!amenity&osm_tag=!shop&osm_tag=!office&osm_tag=!information&osm_tag=!landuse";

    /** Articles that have coordinates but aren't something to go and see. */
    private static final Pattern DULL = Pattern.compile("\\b(stations?|railways?|railroads?|subway|metro|tram|bus|line|road|street|highway|motorway"
            + "|interchange|school|schools|college|hospital|clinic|hotel|motel|hostel|company|corporation|bank|organi[sz]ation|foundation|agency|embassy"
            + "|consulate|disaster|accident|crash|murder|shooting|attack|bombing|fire of|championships?|competition|races?|marathon|tournament"
            + "|festival|election|constituency|newspaper|magazine|radio|television|restaurant|parish|list of|history of)\\b", Pattern.CASE_INSENSITIVE);
    /** The name layer and the town list cover these, so they give way to landmarks. */
    private static final Pattern SETTLED = Pattern.compile("\\b(city|town|village|hamlet|municipality|commune|suburb|neighbou?rhood|district|county"
            + "|region|province|census-designated)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern STRIKING = Pattern.compile("\\b(mountains?|peak|summit|volcano|crater|glacier|waterfalls?|falls|canyon|gorge|valley"
            + "|cliffs?|arch|rock|butte|mesa|cave|caves|island|islet|lake|lagoon|bay|beach|cape|dunes?|desert|oasis|geyser|springs?|reef|fjord|pass"
            + "|castle|fort|fortress|palace|temple|pyramids?|ruins|archaeological|citadel|monastery|cathedral|lighthouse|monument|statue|observatory"
            + "|world heritage|national park|dam|bridge)\\b", Pattern.CASE_INSENSITIVE);

    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(6)).build();

    record Place(String name, String about, double lat, double lon, double weight) {
        String label() {
            return about.isEmpty() ? name : name + " - " + about;
        }
    }

    /** Landmarks around a point, most notable first, and how far out they are complete. */
    record Landmarks(List<Place> places, double reachKm) {
    }

    private PlaceLookup() {
    }

    static CompletableFuture<Landmarks> landmarks(double lat, double lon) {
        return get(WIKIPEDIA + "&generator=geosearch&ggsradius=" + (int) (REACH_KM * 1000) + "&ggslimit=" + MOST_LANDMARKS
                + "&prop=coordinates%7Cdescription%7Cinfo&colimit=max&ggscoord=" + String.format(Locale.US, "%.5f%%7C%.5f", lat, lon))
                .thenApply(body -> readLandmarks(body, lat, lon));
    }

    /** Looks everywhere. Fails only if neither source answers. */
    static CompletableFuture<List<Place>> search(String text) {
        String q = URLEncoder.encode(text, StandardCharsets.UTF_8);
        CompletableFuture<List<Place>> articles = get(WIKIPEDIA
                + "&generator=search&gsrlimit=10&prop=coordinates%7Cdescription&colimit=max&gsrsearch=" + q).thenApply(PlaceLookup::readArticles);
        CompletableFuture<List<Place>> mapped = get(PHOTON + "&q=" + q).thenApply(PlaceLookup::readMapped);
        return articles.handle((a, noArticles) -> mapped.handle((m, noMapped) -> {
            if (noArticles != null && noMapped != null) {
                throw new UncheckedIOException(new IOException("No search answered", noArticles));
            }
            return merge(a == null ? List.of() : a, m == null ? List.of() : m);
        })).thenCompose(f -> f);
    }

    private static CompletableFuture<String> get(String url) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(10))
                .header("User-Agent", "EarthWarpBridge-Minecraft-mod").build();
        return HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)).thenApply(r -> {
            if (r.statusCode() != 200) {
                throw new UncheckedIOException(new IOException("HTTP " + r.statusCode()));
            }
            return r.body();
        });
    }

    private static List<JsonObject> pages(String body) {
        JsonObject root = JsonParser.parseString(body).getAsJsonObject();
        if (root.has("error")) {
            throw new IllegalStateException(root.get("error").toString());
        }
        List<JsonObject> out = new ArrayList<>();
        // Nothing there means no "query" at all
        if (root.has("query") && root.getAsJsonObject("query").has("pages")) {
            root.getAsJsonObject("query").getAsJsonArray("pages").forEach(p -> out.add(p.getAsJsonObject()));
        }
        return out;
    }

    private static Landmarks readLandmarks(String body, double lat, double lon) {
        List<JsonObject> pages = pages(body);
        List<Place> out = new ArrayList<>();
        double furthest = 0;
        for (JsonObject p : pages) {
            Place place = article(p);
            if (place == null) {
                continue;
            }
            furthest = Math.max(furthest, roughKm(lat, lon, place.lat, place.lon));
            if (place.weight > 0) {
                out.add(place);
            }
        }
        out.sort(Comparator.comparingDouble(Place::weight).reversed());
        // In a city the nearest 500 run out early
        return new Landmarks(out, pages.size() < MOST_LANDMARKS ? REACH_KM : Math.min(REACH_KM, furthest));
    }

    private static List<Place> readArticles(String body) {
        List<JsonObject> pages = pages(body);
        pages.sort(Comparator.comparingInt(p -> p.has("index") ? p.get("index").getAsInt() : Integer.MAX_VALUE));
        List<Place> out = new ArrayList<>();
        for (JsonObject p : pages) {
            Place place = article(p);
            if (place != null) {
                out.add(place);
            }
        }
        return out;
    }

    /** Null if the article has no place on Earth. */
    private static Place article(JsonObject p) {
        if (!p.has("coordinates")) {
            return null;
        }
        JsonObject at = p.getAsJsonArray("coordinates").get(0).getAsJsonObject();
        if (at.has("globe") && !"earth".equals(at.get("globe").getAsString())) {
            return null;
        }
        String name = text(p, "title");
        String about = text(p, "description");
        String all = name + " " + about;
        // Long articles are about well-known places
        double weight = p.has("length") ? p.get("length").getAsDouble() : 1;
        if (DULL.matcher(all).find()) {
            weight = 0;
        } else if (SETTLED.matcher(about).find()) {
            weight /= 5;
        } else if (STRIKING.matcher(all).find()) {
            weight *= 4;
        }
        return new Place(name, about, at.get("lat").getAsDouble(), at.get("lon").getAsDouble(), weight);
    }

    private static List<Place> readMapped(String body) {
        List<Place> out = new ArrayList<>();
        for (JsonElement e : JsonParser.parseString(body).getAsJsonObject().getAsJsonArray("features")) {
            JsonObject p = e.getAsJsonObject().getAsJsonObject("properties");
            String name = text(p, "name");
            if (name.isEmpty()) {
                continue;
            }
            String kind = text(p, "osm_value").replace('_', ' ');
            List<String> about = new ArrayList<>();
            for (String part : new String[]{kind.equals("yes") ? "" : kind, text(p, "state"), text(p, "country")}) {
                if (!part.isEmpty()) {
                    about.add(part);
                }
            }
            var at = e.getAsJsonObject().getAsJsonObject("geometry").getAsJsonArray("coordinates");
            out.add(new Place(name, String.join(", ", about), at.get(1).getAsDouble(), at.get(0).getAsDouble(), 1));
        }
        return out;
    }

    /** The best few articles first, then the map's own names, without repeating a place. */
    private static List<Place> merge(List<Place> articles, List<Place> mapped) {
        List<Place> out = new ArrayList<>();
        for (Place p : articles) {
            if (out.size() < 4) {
                addNew(out, p);
            }
        }
        for (List<Place> rest : List.of(mapped, articles)) {
            for (Place p : rest) {
                if (out.size() < MOST_FOUND) {
                    addNew(out, p);
                }
            }
        }
        return out;
    }

    private static void addNew(List<Place> out, Place p) {
        if (out.stream().noneMatch(o -> o.name.equalsIgnoreCase(p.name) && roughKm(o.lat, o.lon, p.lat, p.lon) < 5)) {
            out.add(p);
        }
    }

    private static String text(JsonObject o, String key) {
        return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsString() : "";
    }

    /** Good enough over short distances. */
    static double roughKm(double lat1, double lon1, double lat2, double lon2) {
        double dLon = Math.abs(lon2 - lon1) % 360;
        return 111.2 * Math.hypot(lat2 - lat1, Math.min(dLon, 360 - dLon) * Math.cos(Math.toRadians((lat1 + lat2) / 2)));
    }
}
