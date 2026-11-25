package ddns.wadosm.groomlet.enrich;

import ddns.wadosm.groomlet.source.Listing;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;
import java.util.zip.GZIPInputStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The rules against 57 hand-labelled offers (allowed values per field, "?" where the ad does not say): 45 labelled to
 * tune and test the rules, 12 for phrasings found by mining a language model's quotes; the grooming facts (heating,
 * floor covering, shower...) labelled for all 57 later.
 */
class FactsExtractorTest {

    private static final String UNKNOWN = "?";
    /** Known misses: "prysznice" of the building's gym read as water in the unit. */
    private static final Set<String> KNOWN_MISSES = Set.of("nieruchomosci-online:26677240.water=tak");

    private final FactsExtractor extractor = new FactsExtractor();

    private static final Map<String, Function<OfferFacts, String>> FIELDS = new LinkedHashMap<>();

    static {
        FIELDS.put("floor", facts -> Optional.ofNullable(facts.floor()).map(OfferFacts.Floor::label).orElse(UNKNOWN));
        FIELDS.put("use", facts -> Optional.ofNullable(facts.use()).map(OfferFacts.Use::label).orElse(UNKNOWN));
        FIELDS.put("streetEntrance", facts -> yesNo(facts.streetEntrance()));
        FIELDS.put("shopWindow", facts -> yesNo(facts.shopWindow()));
        FIELDS.put("water", facts -> yesNo(facts.water()));
        FIELDS.put("sewage", facts -> yesNo(facts.sewage()));
        FIELDS.put("toilet", facts -> yesNo(facts.toilet()));
        FIELDS.put("ventilation", facts -> yesNo(facts.ventilation()));
        FIELDS.put("parking", facts -> yesNo(facts.parking()));
        FIELDS.put("residential", facts -> yesNo(facts.residential()));
        FIELDS.put("noSteps", facts -> yesNo(facts.noSteps()));
        FIELDS.put("heating", facts -> lower(facts.heating()));
        FIELDS.put("hotWater", facts -> lower(facts.hotWater()));
        FIELDS.put("flooring", facts -> facts.floorings().isEmpty() ? UNKNOWN
                : facts.floorings().stream().map(FactsExtractorTest::lower).sorted().collect(Collectors.joining("+")));
        FIELDS.put("airConditioning", facts -> yesNo(facts.airConditioning()));
        FIELDS.put("bathPoint", facts -> yesNo(facts.bathPoint()));
        FIELDS.put("animals", facts -> lower(facts.animals()));
        FIELDS.put("grooming", facts -> yesNo(facts.grooming()));
    }

    private static String lower(Enum<?> value) {
        return value == null ? UNKNOWN : value.name().toLowerCase(Locale.ROOT);
    }

    private static String yesNo(Boolean value) {
        return value == null ? UNKNOWN : value ? KeywordFacts.YES : KeywordFacts.NO;
    }

    @Test
    void readsTheLabelledOffers() throws IOException {
        JsonNode fixture = fixture();
        Set<String> boilerplate = StreamSupport.stream(fixture.path("boilerplate").spliterator(), false).map(JsonNode::asString)
                .collect(Collectors.toSet());
        List<String> misses = new ArrayList<>();
        int checked = 0;
        for (JsonNode offer : fixture.path("offers")) {
            Listing listing = ListingJson.of(offer.path("listing"));
            OfferFacts facts = extractor.extract(listing, extractor.input(listing, boilerplate));
            for (Map.Entry<String, JsonNode> expected : offer.path("expected").properties()) {
                List<String> allowed = StreamSupport.stream(expected.getValue().spliterator(), false).map(JsonNode::asString).toList();
                String value = FIELDS.get(expected.getKey()).apply(facts);
                checked++;
                if (!allowed.contains(value)) {
                    misses.add(offer.path("id").asString() + "." + expected.getKey() + "=" + value);
                }
            }
        }

        assertThat(checked).isGreaterThan(900);
        assertThat(misses).containsExactlyInAnyOrderElementsOf(KNOWN_MISSES);
    }

    private static JsonNode fixture() throws IOException {
        try (InputStream stream = new GZIPInputStream(FactsExtractorTest.class.getResourceAsStream("/facts/labelled-offers.json.gz"))) {
            return JsonMapper.builder().build().readTree(stream);
        }
    }
}
