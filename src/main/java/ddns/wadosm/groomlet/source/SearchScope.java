package ddns.wadosm.groomlet.source;

import io.micronaut.core.annotation.Nullable;

/**
 * Which search of a portal found an offer: one of the two districts the salon may be in, or the whole city. An offer
 * found by a district search is in that district according to the portal; one found only by the city search has to
 * say where it is itself (see {@code location.Locator}).
 *
 * @param district the district's name as in the gazetteer, null for the whole city
 */
public enum SearchScope {

    MOKOTOW("Mokotów"),
    URSYNOW("Ursynów"),
    WARSAW(null);

    private final String district;

    SearchScope(@Nullable String district) {
        this.district = district;
    }

    @Nullable
    public String district() {
        return district;
    }
}
