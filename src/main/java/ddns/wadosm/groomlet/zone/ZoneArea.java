package ddns.wadosm.groomlet.zone;

import ddns.wadosm.groomlet.location.Rings;
import ddns.wadosm.groomlet.source.Geo;
import io.micronaut.serde.annotation.Serdeable;

import java.util.List;

/**
 * A named area as a polygon of [lat, lon] points.
 */
@Serdeable
public record ZoneArea(String name, List<List<Double>> points) {

    public boolean contains(Geo geo) {
        return Rings.contains(points, geo);
    }

    public double metersToEdge(Geo geo) {
        return Rings.metersToEdge(points, geo);
    }
}
