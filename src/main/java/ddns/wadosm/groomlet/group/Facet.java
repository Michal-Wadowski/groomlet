package ddns.wadosm.groomlet.group;

import ddns.wadosm.groomlet.enrich.OfferFacts;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * A fact a place can be filtered by, with the values it can take; the API names it in lower camel case
 * ({@code hotWater}) and its values in lower case ({@code electric}). A place whose ad does not say has no value.
 */
public enum Facet {
    FLOOR(facts -> Optional.ofNullable(facts.floor()).map(Facet::floor).map(Set::of).orElse(Set.of())),
    WATER(facts -> yesNo(facts.water())),
    TOILET(facts -> yesNo(facts.toilet())),
    VENTILATION(facts -> yesNo(facts.ventilation())),
    HEATING(facts -> name(facts.heating())),
    HOT_WATER(facts -> name(facts.hotWater())),
    FLOORING(facts -> facts.floorings().stream().map(Facet::lower).collect(Collectors.toSet())),
    AIR_CONDITIONING(facts -> yesNo(facts.airConditioning())),
    PARKING(facts -> yesNo(facts.parking())),
    USE(facts -> name(facts.use())),
    ANIMALS(facts -> name(facts.animals()));

    static final String YES = "yes";
    static final String NO = "no";
    /** The floor values: ground counts the high ground floor and a unit on several storeys (which has one). */
    private static final Map<OfferFacts.Floor, String> FLOORS = Map.of(OfferFacts.Floor.BASEMENT, "basement",
            OfferFacts.Floor.GROUND, "ground", OfferFacts.Floor.HIGH_GROUND, "ground", OfferFacts.Floor.SEVERAL, "ground",
            OfferFacts.Floor.FIRST, "first", OfferFacts.Floor.SECOND, "above1", OfferFacts.Floor.THIRD, "above1",
            OfferFacts.Floor.FOURTH_OR_HIGHER, "above1");

    private final Function<OfferFacts, Set<String>> values;

    Facet(Function<OfferFacts, Set<String>> values) {
        this.values = values;
    }

    /** The place's values; empty when its ad does not say. */
    public Set<String> valuesOf(OfferFacts facts) {
        return facts == null ? Set.of() : values.apply(facts);
    }

    public String apiName() {
        List<String> parts = Arrays.stream(name().toLowerCase(Locale.ROOT).split("_")).toList();
        return parts.getFirst() + parts.stream().skip(1).map(part -> Character.toUpperCase(part.charAt(0)) + part.substring(1))
                .collect(Collectors.joining());
    }

    public static Optional<Facet> byApiName(String apiName) {
        return Arrays.stream(values()).filter(facet -> facet.apiName().equals(apiName)).findFirst();
    }

    private static String floor(OfferFacts.Floor floor) {
        return FLOORS.get(floor);
    }

    private static Set<String> yesNo(Boolean value) {
        return value == null ? Set.of() : Set.of(value ? YES : NO);
    }

    private static Set<String> name(Enum<?> value) {
        return value == null ? Set.of() : Set.of(lower(value));
    }

    private static String lower(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }
}
