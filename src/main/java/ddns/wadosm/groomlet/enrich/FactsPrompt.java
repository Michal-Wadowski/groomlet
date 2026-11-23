package ddns.wadosm.groomlet.enrich;

import ddns.wadosm.groomlet.GroomletProperties;
import ddns.wadosm.groomlet.parse.Texts;
import ddns.wadosm.groomlet.source.Listing;
import jakarta.inject.Singleton;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The request that reads an offer: a fixed system prompt ({@code llm/facts-system.md}, with the field definitions and
 * one example), a JSON schema, and the offer's text. Yes/no fields are "tak"/"nie"/"?" rather than booleans: the small
 * model otherwise writes false for everything the ad does not mention.
 * <p>
 * The offer's text: title, address, the portal's parameters, the description, then the paragraphs of the offer page
 * (Readability) that the description does not already contain (Otodom's "Media: woda prąd", "Piętro: parter"), cut to
 * {@code max-input-chars}: prompt processing is the slow part (~70 tokens/s).
 */
@Singleton
public class FactsPrompt {

    static final String UNKNOWN = "?";
    static final String YES = "tak";
    static final String NO = "nie";
    static final List<String> YES_NO_FIELDS = List.of("streetEntrance", "shopWindow", "water", "sewage", "toilet", "ventilation", "parking",
            "residential", "noSteps");
    private static final int USE_TEXT_MAX = 60;
    private static final int NOTES_MAX = 160;
    private static final int HASH_PREFIX = 12;
    private static final String CACHE_KEY_PREFIX = "groomlet-facts-";
    /** A page paragraph shorter than this is navigation or a label, not information. */
    private static final int MIN_PARAGRAPH = 12;
    private static final String TRUNCATED = "\n…";

    private final String system;
    private final Map<String, Object> schema;
    private final String version;
    private final int maxInputChars;

    public FactsPrompt(GroomletProperties properties) {
        this.system = resource("/llm/facts-system.md");
        this.schema = buildSchema();
        this.version = sha256(system + JsonMapper.builder().build().writeValueAsString(schema)).substring(0, HASH_PREFIX);
        this.maxInputChars = properties.llm().maxInputChars();
    }

    public String system() {
        return system;
    }

    public Map<String, Object> schema() {
        return schema;
    }

    /** Names the server's prompt cache of the system prompt; a changed prompt gets a new one. */
    public String cacheKey() {
        return CACHE_KEY_PREFIX + version;
    }

    /** Identifies a reading: the same text with the same prompt is never read twice. */
    public String hash(String input) {
        return sha256(version + "\n" + input);
    }

    public String input(Listing listing) {
        StringBuilder text = new StringBuilder();
        line(text, "Tytuł", listing.title());
        line(text, "Adres", listing.address());
        Map<String, String> attributes = Optional.ofNullable(listing.attributes()).orElse(Map.of());
        if (!attributes.isEmpty()) {
            text.append("\nParametry:\n");
            attributes.forEach((name, value) -> text.append("- ").append(name).append(": ").append(value).append('\n'));
        }
        String description = Optional.ofNullable(listing.description()).orElse("").strip();
        if (!description.isEmpty()) {
            text.append("\nOpis:\n").append(description).append('\n');
        }
        String extra = pageExtras(listing.pageText(), description + " " + attributes);
        if (!extra.isEmpty()) {
            text.append("\nZe strony ogłoszenia:\n").append(extra).append('\n');
        }
        String input = text.toString().strip();
        return input.length() <= maxInputChars ? input : input.substring(0, maxInputChars) + TRUNCATED;
    }

    /**
     * Paragraphs (lines) of the page text that are not already in the description.
     */
    static String pageExtras(String pageText, String known) {
        if (Texts.isBlank(pageText)) {
            return "";
        }
        String normalizedKnown = Texts.normalize(known);
        return pageText.lines().map(String::strip)
                .filter(line -> line.length() >= MIN_PARAGRAPH)
                .filter(line -> !normalizedKnown.contains(Texts.normalize(line)))
                .distinct()
                .collect(Collectors.joining("\n"));
    }

    public OfferFacts parse(String reply) {
        JsonNode node = JsonMapper.builder().build().readTree(reply);
        Function<String, Boolean> yesNo = field -> switch (node.path(field).asString(UNKNOWN)) {
            case YES -> true;
            case NO -> false;
            default -> null;
        };
        return new OfferFacts(
                OfferFacts.Floor.byLabel(node.path("floor").asString("")).orElse(null),
                OfferFacts.Use.byLabel(node.path("use").asString("")).orElse(null),
                text(node, "useText"),
                yesNo.apply("streetEntrance"),
                yesNo.apply("shopWindow"),
                yesNo.apply("water"),
                yesNo.apply("sewage"),
                yesNo.apply("toilet"),
                yesNo.apply("ventilation"),
                yesNo.apply("parking"),
                yesNo.apply("residential"),
                yesNo.apply("noSteps"),
                text(node, "notes"));
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.path(field);
        return value.isString() && !value.asString().isBlank() ? value.asString().strip() : null;
    }

    private static void line(StringBuilder text, String label, String value) {
        if (!Texts.isBlank(value)) {
            text.append(label).append(": ").append(value.strip()).append('\n');
        }
    }

    private static Map<String, Object> buildSchema() {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("floor", Map.of("enum", nullable(Arrays.stream(OfferFacts.Floor.values()).map(OfferFacts.Floor::label))));
        properties.put("use", Map.of("enum", nullable(Arrays.stream(OfferFacts.Use.values()).map(OfferFacts.Use::label))));
        properties.put("useText", Map.of("type", List.of("string", "null"), "maxLength", USE_TEXT_MAX));
        YES_NO_FIELDS.forEach(field -> properties.put(field, Map.of("enum", List.of(YES, NO, UNKNOWN))));
        properties.put("notes", Map.of("type", List.of("string", "null"), "maxLength", NOTES_MAX));
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("additionalProperties", false);
        schema.put("properties", properties);
        schema.put("required", List.copyOf(properties.keySet()));
        return schema;
    }

    private static List<Object> nullable(Stream<String> values) {
        List<Object> list = new ArrayList<>(values.toList());
        list.add(null);
        return list;
    }

    private static String resource(String name) {
        try (InputStream stream = FactsPrompt.class.getResourceAsStream(name)) {
            if (stream == null) {
                throw new IllegalStateException("No resource " + name);
            }
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8).strip();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String sha256(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
