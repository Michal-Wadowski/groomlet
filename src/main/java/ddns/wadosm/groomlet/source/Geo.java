package ddns.wadosm.groomlet.source;

import io.micronaut.serde.annotation.Serdeable;

/**
 * @param precise false when the portal gives only an approximate point (district centre, blurred pin), which is not
 *                good enough to decide whether the offer lies in the search zone
 */
@Serdeable
public record Geo(double lat, double lon, boolean precise) {

    private static final double EARTH_RADIUS_METERS = 6_371_000;

    public double metersTo(Geo other) {
        double lat1 = Math.toRadians(lat);
        double lat2 = Math.toRadians(other.lat);
        double deltaLat = lat2 - lat1;
        double deltaLon = Math.toRadians(other.lon - lon);
        double a = Math.pow(Math.sin(deltaLat / 2), 2) + Math.cos(lat1) * Math.cos(lat2) * Math.pow(Math.sin(deltaLon / 2), 2);
        return 2 * EARTH_RADIUS_METERS * Math.asin(Math.sqrt(a));
    }
}
