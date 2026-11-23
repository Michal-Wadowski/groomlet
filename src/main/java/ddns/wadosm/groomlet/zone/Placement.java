package ddns.wadosm.groomlet.zone;

import ddns.wadosm.groomlet.location.Location;
import io.micronaut.serde.annotation.Serdeable;

/**
 * Whether an offer is in the search range (Mokotów, Ursynów) and where it is.
 *
 * @param reason   why it is in or out of the range, shown in the app
 * @param core     in Służew/Ksawerów, the preferred part (see {@link SearchZone})
 * @param location district, quarter and street
 */
@Serdeable
public record Placement(boolean inZone, String reason, boolean core, Location location) {
}
