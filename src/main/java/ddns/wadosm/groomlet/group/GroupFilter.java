package ddns.wadosm.groomlet.group;

import ddns.wadosm.groomlet.enrich.OfferFacts;
import io.micronaut.core.annotation.Nullable;

import java.util.Map;
import java.util.Set;

/**
 * @param view    which groups: {@link View}
 * @param query   words that must all appear in the title, address or description (diacritics ignored)
 * @param include per facet, values one of which a place must have ("must have")
 * @param exclude per facet, values a place must not have ("rule out"); {@value #UNKNOWN} rules out the places whose ad
 *                does not state that facet
 * @param rest    the other way round: only the places the facet filters drop (to check what they leave out)
 */
public record GroupFilter(View view,
                          @Nullable Double areaMin,
                          @Nullable Double areaMax,
                          @Nullable Double priceMin,
                          @Nullable Double priceMax,
                          @Nullable String query,
                          Sort sort,
                          Map<Facet, Set<String>> include,
                          Map<Facet, Set<String>> exclude,
                          boolean rest) {

    /** The value of a facet an ad does not state, for {@link #exclude}. */
    public static final String UNKNOWN = "unknown";

    public GroupFilter(View view, Double areaMin, Double areaMax, Double priceMin, Double priceMax, String query, Sort sort) {
        this(view, areaMin, areaMax, priceMin, priceMax, query, sort, Map.of(), Map.of(), false);
    }

    /** Whether the place is listed: it matches the facets, or with {@link #rest} it does not. */
    public boolean lists(@Nullable OfferFacts facts) {
        return matches(facts) != rest;
    }

    /**
     * A place whose ad does not state a facet passes it, unless {@value #UNKNOWN} is ruled out for it. A stated value
     * drops it when ruled out, or when the facet has values to have and this is none of them.
     */
    public boolean matches(@Nullable OfferFacts facts) {
        for (Facet facet : Facet.values()) {
            Set<String> values = facet.valuesOf(facts);
            Set<String> unwanted = exclude.getOrDefault(facet, Set.of());
            if (values.isEmpty()) {
                if (unwanted.contains(UNKNOWN)) {
                    return false;
                }
                continue;
            }
            Set<String> wanted = include.getOrDefault(facet, Set.of());
            if (values.stream().anyMatch(unwanted::contains) || !wanted.isEmpty() && values.stream().noneMatch(wanted::contains)) {
                return false;
            }
        }
        return true;
    }

    public enum View {
        /** Active, in the zone, not dismissed. */
        ACTIVE,
        FAVORITES,
        DISMISSED,
        /** Active, in the area range but outside the zone: to check the zone filter. */
        OUTSIDE,
        /** Ended, not dismissed. */
        ENDED
    }

    public enum Sort {
        NEWEST, PRICE, AREA, PRICE_PER_M2, GROOMING
    }
}
