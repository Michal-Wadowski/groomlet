package ddns.wadosm.groomlet.zone;

import ddns.wadosm.groomlet.source.Geo;
import io.micronaut.serde.annotation.Serdeable;

import java.util.List;

/**
 * A named area as a polygon of [lat, lon] points.
 */
@Serdeable
public record ZoneArea(String name, List<List<Double>> points) {

    private static final int LAT = 0;
    private static final int LON = 1;
    private static final double METERS_PER_DEGREE_LAT = 111_320;

    /** Ray casting: the point is inside when a ray to the east crosses the outline an odd number of times. */
    public boolean contains(Geo geo) {
        boolean inside = false;
        for (int i = 0, j = points.size() - 1; i < points.size(); j = i++) {
            double latI = points.get(i).get(LAT);
            double lonI = points.get(i).get(LON);
            double latJ = points.get(j).get(LAT);
            double lonJ = points.get(j).get(LON);
            if ((latI > geo.lat()) != (latJ > geo.lat())
                    && geo.lon() < (lonJ - lonI) * (geo.lat() - latI) / (latJ - latI) + lonI) {
                inside = !inside;
            }
        }
        return inside;
    }

    /** Distance from the point to the nearest edge of the outline (flat approximation, fine at city scale). */
    public double metersToEdge(Geo geo) {
        double metersPerDegreeLon = METERS_PER_DEGREE_LAT * Math.cos(Math.toRadians(geo.lat()));
        double nearest = Double.MAX_VALUE;
        for (int i = 0, j = points.size() - 1; i < points.size(); j = i++) {
            double ax = (points.get(j).get(LON) - geo.lon()) * metersPerDegreeLon;
            double ay = (points.get(j).get(LAT) - geo.lat()) * METERS_PER_DEGREE_LAT;
            double bx = (points.get(i).get(LON) - geo.lon()) * metersPerDegreeLon;
            double by = (points.get(i).get(LAT) - geo.lat()) * METERS_PER_DEGREE_LAT;
            double dx = bx - ax;
            double dy = by - ay;
            double length = dx * dx + dy * dy;
            double t = length == 0 ? 0 : Math.max(0, Math.min(1, -(ax * dx + ay * dy) / length));
            nearest = Math.min(nearest, Math.hypot(ax + t * dx, ay + t * dy));
        }
        return nearest;
    }
}
