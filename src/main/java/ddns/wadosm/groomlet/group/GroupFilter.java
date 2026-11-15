package ddns.wadosm.groomlet.group;

import io.micronaut.core.annotation.Nullable;

/**
 * @param view   which groups: {@link View}
 * @param query  words that must all appear in the title, address or description (diacritics ignored)
 */
public record GroupFilter(View view,
                          @Nullable Double areaMin,
                          @Nullable Double areaMax,
                          @Nullable Double priceMin,
                          @Nullable Double priceMax,
                          @Nullable String source,
                          @Nullable String query,
                          Sort sort) {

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
