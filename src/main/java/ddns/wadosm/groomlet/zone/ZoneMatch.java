package ddns.wadosm.groomlet.zone;

import io.micronaut.serde.annotation.Serdeable;

/**
 * @param reason why the offer is (or is not) in the zone, shown in the app
 */
@Serdeable
public record ZoneMatch(boolean inZone, String reason) {
}
