package ddns.wadosm.groomlet.group;

import ddns.wadosm.groomlet.enrich.OfferFacts;
import io.micronaut.core.annotation.Nullable;

import java.util.Set;
import java.util.function.Function;

/**
 * @param view   which groups: {@link View}
 * @param query    words that must all appear in the title, address or description (diacritics ignored)
 * @param district only places that may be in this district
 * @param quarter  only places in this MSI quarter
 * @param coreOnly only places in Służew/Ksawerów
 * @param maxFloor only places known to be at most on this floor (0: ground floor, -1: basement)
 * @param use      only places whose current or former use is this
 * @param features only places known to have all of these
 */
public record GroupFilter(View view,
                          @Nullable Double areaMin,
                          @Nullable Double areaMax,
                          @Nullable Double priceMin,
                          @Nullable Double priceMax,
                          @Nullable String source,
                          @Nullable String query,
                          Sort sort,
                          @Nullable String district,
                          @Nullable String quarter,
                          boolean coreOnly,
                          @Nullable Integer maxFloor,
                          @Nullable OfferFacts.Use use,
                          Set<Feature> features) {

    public GroupFilter(View view, Double areaMin, Double areaMax, Double priceMin, Double priceMax, String source, String query, Sort sort) {
        this(view, areaMin, areaMax, priceMin, priceMax, source, query, sort, null, null, false, null, null, Set.of());
    }

    /**
     * Facts read by the language model that a place must have (known and "yes").
     */
    public enum Feature {
        STREET_ENTRANCE(OfferFacts::streetEntrance),
        SHOP_WINDOW(OfferFacts::shopWindow),
        WATER(OfferFacts::water),
        TOILET(OfferFacts::toilet),
        PARKING(OfferFacts::parking),
        NO_STEPS(OfferFacts::noSteps),
        NOT_RESIDENTIAL(facts -> facts.residential() == null ? null : !facts.residential());

        private final Function<OfferFacts, Boolean> value;

        Feature(Function<OfferFacts, Boolean> value) {
            this.value = value;
        }

        public boolean presentIn(OfferFacts facts) {
            return Boolean.TRUE.equals(value.apply(facts));
        }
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
        NEWEST, PRICE, AREA, PRICE_PER_M2
    }
}
