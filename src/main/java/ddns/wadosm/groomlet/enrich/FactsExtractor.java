package ddns.wadosm.groomlet.enrich;

import ddns.wadosm.groomlet.source.Listing;
import jakarta.inject.Singleton;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/**
 * Reads an offer's facts with keyword rules ({@link KeywordFacts}, {@link UseAndNotes}) from its cleaned text
 * ({@link OfferText}). Deterministic and instant. A small language model was tried and dropped: it guessed and
 * misread negation, shared toilets and suggestions ("idealny na salon"), where these rules were right on 99% of the
 * fields of labelled offers.
 */
@Singleton
public class FactsExtractor {

    /** Part of every input hash: raise it when the rules change, so every offer is read again. */
    static final String VERSION = "rules-2";

    public String version() {
        return VERSION;
    }

    public String input(Listing listing, Set<String> boilerplate) {
        return OfferText.of(listing, boilerplate);
    }

    /** Identifies a reading: the same text with the same rules is never read twice. */
    public String hash(String input) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest((VERSION + "\n" + input).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public OfferFacts extract(Listing listing, String input) {
        Map<String, String> attributes = Optional.ofNullable(listing.attributes()).orElse(Map.of());
        Map<String, KeywordFacts.Found> found = KeywordFacts.of(input, attributes);
        Map<String, List<KeywordFacts.Found>> grooming = GroomingFacts.of(input);
        Function<String, Optional<String>> groomingValue = field -> Optional.ofNullable(grooming.get(field)).map(List::getFirst)
                .map(KeywordFacts.Found::value);
        Function<String, Boolean> yesNo = field -> Optional.ofNullable(found.get(field))
                .map(fact -> fact.value().equals(KeywordFacts.YES)).orElse(null);
        return new OfferFacts(
                Optional.ofNullable(found.get(KeywordFacts.FLOOR)).flatMap(fact -> OfferFacts.Floor.byLabel(fact.value())).orElse(null),
                UseAndNotes.use(Optional.ofNullable(listing.title()).orElse(""), input, attributes).orElse(null),
                null,
                yesNo.apply("streetEntrance"),
                yesNo.apply("shopWindow"),
                yesNo.apply("water"),
                yesNo.apply("sewage"),
                yesNo.apply("toilet"),
                yesNo.apply("ventilation"),
                yesNo.apply("parking"),
                yesNo.apply(KeywordFacts.RESIDENTIAL),
                yesNo.apply("noSteps"),
                UseAndNotes.notes(input).orElse(null),
                groomingValue.apply(GroomingFacts.HEATING).map(FactsExtractor::heat).orElse(null),
                groomingValue.apply(GroomingFacts.HOT_WATER).map(FactsExtractor::heat).orElse(null),
                grooming.getOrDefault(GroomingFacts.FLOORING, List.of()).stream()
                        .map(floor -> OfferFacts.Flooring.valueOf(floor.value().toUpperCase(Locale.ROOT))).toList(),
                groomingValue.apply(GroomingFacts.AIR_CONDITIONING).map(KeywordFacts.YES::equals).orElse(null),
                groomingValue.apply(GroomingFacts.BATH_POINT).map(KeywordFacts.YES::equals).orElse(null),
                groomingValue.apply(GroomingFacts.ANIMALS).map(value -> OfferFacts.Animals.valueOf(value.toUpperCase(Locale.ROOT))).orElse(null),
                groomingValue.apply(GroomingFacts.GROOMING).map(KeywordFacts.YES::equals).orElse(null));
    }

    private static OfferFacts.Heat heat(String source) {
        return OfferFacts.Heat.valueOf(source.toUpperCase(Locale.ROOT));
    }
}
