package ddns.wadosm.groomlet.location;

import io.micronaut.core.annotation.Nullable;
import io.micronaut.serde.annotation.Serdeable;
import lombok.With;

import java.util.List;

/**
 * Where an offer is, as far as its position or its text tell.
 *
 * @param district  the district, when known for sure
 * @param quarter   the MSI quarter of that district, when known
 * @param street    the street named in the offer, as the gazetteer spells it
 * @param districts the districts it may be in when the district is not certain (a street through several), else the
 *                  district alone; empty when nothing is known
 * @param basis     what decided it
 * @param reason    the evidence, shown in the app ("ul. Puławska", "pozycja")
 */
@Serdeable
@With
public record Location(@Nullable String district,
                       @Nullable String quarter,
                       @Nullable String street,
                       List<String> districts,
                       Basis basis,
                       String reason) {

    public static final Location UNKNOWN = new Location(null, null, null, List.of(), Basis.NONE, "brak wskazówek");

    public enum Basis {
        /** The portal's precise pin. */
        POSITION,
        /** A street, quarter or district in the title or address. */
        HEADING,
        /** A quarter, district or street of Mokotów/Ursynów in the description. */
        DESCRIPTION,
        /** Only the district search of the portal that found it. */
        PORTAL,
        NONE
    }

    public boolean known() {
        return !districts.isEmpty();
    }

    /**
     * True when every district it may be in is one of these.
     */
    public boolean within(List<String> wanted) {
        return known() && wanted.containsAll(districts);
    }
}
