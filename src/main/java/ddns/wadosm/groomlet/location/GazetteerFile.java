package ddns.wadosm.groomlet.location;

import io.micronaut.core.annotation.Nullable;
import io.micronaut.serde.annotation.Serdeable;

import java.util.List;

/**
 * {@code warsaw.json} as built by {@code tools/gazetteer/build_gazetteer.py}: outlines are lists of rings of
 * [lat, lon] points.
 */
@Serdeable
record GazetteerFile(String source, List<District> districts, List<Street> streets) {

    @Serdeable
    record District(String name, long osmId, List<List<List<Double>>> rings, List<Quarter> quarters) {
    }

    @Serdeable
    record Quarter(String name, long osmId, List<List<List<Double>>> rings) {
    }

    /**
     * @param places one per quarter the street runs through: the centre of its parts there
     */
    @Serdeable
    record Street(String name, List<StreetPlace> places) {
    }

    @Serdeable
    record StreetPlace(String district, @Nullable String quarter, double lat, double lon) {
    }
}
