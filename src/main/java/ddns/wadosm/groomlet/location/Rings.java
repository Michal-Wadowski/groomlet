package ddns.wadosm.groomlet.location;

import ddns.wadosm.groomlet.source.Geo;

import java.util.List;

/**
 * Geometry on outlines given as rings of [lat, lon] points, flat approximation (fine at city scale).
 */
public final class Rings {

    private static final int LAT = 0;
    private static final int LON = 1;
    private static final double METERS_PER_DEGREE_LAT = 111_320;

    private Rings() {
    }

    /** Ray casting: the point is inside when a ray to the east crosses the outline an odd number of times. */
    public static boolean contains(List<List<Double>> ring, Geo geo) {
        boolean inside = false;
        for (int i = 0, j = ring.size() - 1; i < ring.size(); j = i++) {
            double latI = ring.get(i).get(LAT);
            double lonI = ring.get(i).get(LON);
            double latJ = ring.get(j).get(LAT);
            double lonJ = ring.get(j).get(LON);
            if ((latI > geo.lat()) != (latJ > geo.lat())
                    && geo.lon() < (lonJ - lonI) * (geo.lat() - latI) / (latJ - latI) + lonI) {
                inside = !inside;
            }
        }
        return inside;
    }

    /** Distance from the point to the nearest edge of the outline. */
    public static double metersToEdge(List<List<Double>> ring, Geo geo) {
        double metersPerDegreeLon = METERS_PER_DEGREE_LAT * Math.cos(Math.toRadians(geo.lat()));
        double nearest = Double.MAX_VALUE;
        for (int i = 0, j = ring.size() - 1; i < ring.size(); j = i++) {
            double ax = (ring.get(j).get(LON) - geo.lon()) * metersPerDegreeLon;
            double ay = (ring.get(j).get(LAT) - geo.lat()) * METERS_PER_DEGREE_LAT;
            double bx = (ring.get(i).get(LON) - geo.lon()) * metersPerDegreeLon;
            double by = (ring.get(i).get(LAT) - geo.lat()) * METERS_PER_DEGREE_LAT;
            double dx = bx - ax;
            double dy = by - ay;
            double length = dx * dx + dy * dy;
            double t = length == 0 ? 0 : Math.max(0, Math.min(1, -(ax * dx + ay * dy) / length));
            nearest = Math.min(nearest, Math.hypot(ax + t * dx, ay + t * dy));
        }
        return nearest;
    }

    public static boolean containsAny(List<List<List<Double>>> rings, Geo geo) {
        return rings.stream().anyMatch(ring -> contains(ring, geo));
    }

    /** 0 inside, else the distance to the nearest ring. */
    public static double metersOutside(List<List<List<Double>>> rings, Geo geo) {
        return containsAny(rings, geo) ? 0 : rings.stream().mapToDouble(ring -> metersToEdge(ring, geo)).min().orElse(Double.MAX_VALUE);
    }
}
