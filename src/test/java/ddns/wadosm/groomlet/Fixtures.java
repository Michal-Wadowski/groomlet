package ddns.wadosm.groomlet;

import ddns.wadosm.groomlet.source.Fetcher;
import ddns.wadosm.groomlet.source.Page;
import ddns.wadosm.groomlet.location.Gazetteer;
import ddns.wadosm.groomlet.location.Locator;
import ddns.wadosm.groomlet.zone.SearchZone;
import ddns.wadosm.groomlet.zone.ZoneClassifier;
import io.micronaut.serde.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/**
 * Real portal pages captured on 2026-11-15 (src/test/resources/fixtures, gzipped), and a fetcher that serves them.
 */
public final class Fixtures {

    private Fixtures() {
    }

    public static String read(String name) {
        try (InputStream stream = Fixtures.class.getResourceAsStream("/fixtures/" + name + ".gz")) {
            if (stream == null) {
                throw new IllegalArgumentException("No fixture " + name);
            }
            return new String(new GZIPInputStream(stream).readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static Page page(String name, String url) {
        return new Page(200, read(name), url);
    }

    private static Gazetteer gazetteer;

    public static SearchZone zone() {
        return new SearchZone(ObjectMapper.getDefault());
    }

    /** The real gazetteer (src/main/resources/warsaw.json.gz), read once: it is a few MB. */
    public static synchronized Gazetteer gazetteer() {
        if (gazetteer == null) {
            gazetteer = new Gazetteer(ObjectMapper.getDefault());
        }
        return gazetteer;
    }

    public static Locator locator() {
        return new Locator(gazetteer());
    }

    public static ZoneClassifier classifier() {
        return new ZoneClassifier(zone(), locator(), gazetteer());
    }

    public static GroomletProperties properties() {
        return new GroomletProperties(25, 60, "test-agent", new GroomletProperties.Crawl(Duration.ofHours(1), Duration.ZERO,
                Duration.ZERO, Duration.ZERO, Duration.ofSeconds(5), 150, 2, Duration.ofDays(180), Duration.ofDays(60), 4),
                new GroomletProperties.Llm(true, "http://llm/v1", "test-model", Duration.ofMinutes(1), Duration.ofMinutes(5),
                        Duration.ofMinutes(20), Duration.ofSeconds(20), 4500, 320, 3, Duration.ofHours(6)));
    }

    /**
     * Answers by the first URL fragment that matches; anything else is a 404.
     */
    public static final class FakeFetcher implements Fetcher {

        private final Map<String, Page> pages = new LinkedHashMap<>();
        private final List<String> requested = new ArrayList<>();

        public FakeFetcher on(String urlFragment, String fixture) {
            pages.put(urlFragment, page(fixture, "https://fixture/" + urlFragment));
            return this;
        }

        public FakeFetcher on(String urlFragment, Page page) {
            pages.put(urlFragment, page);
            return this;
        }

        @Override
        public Page get(String url) {
            requested.add(url);
            return pages.entrySet().stream().filter(entry -> url.contains(entry.getKey())).map(Map.Entry::getValue).findFirst()
                    .orElse(new Page(404, "", url));
        }

        public List<String> requested() {
            return requested;
        }
    }
}
