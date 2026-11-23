package ddns.wadosm.groomlet.location;

import ddns.wadosm.groomlet.source.Geo;
import io.micronaut.serde.ObjectMapper;
import jakarta.inject.Singleton;

import java.io.IOException;
import java.io.InputStream;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.zip.GZIPInputStream;

/**
 * Warsaw's districts, their MSI quarters with outlines, and every named street with the quarters it runs through, from
 * OpenStreetMap ({@code warsaw.json.gz}, built by {@code tools/gazetteer/build_gazetteer.py}).
 */
@Singleton
public class Gazetteer {

    /** A pin this close outside every quarter (simplified outlines, river banks) still belongs to the nearest one. */
    static final double EDGE_TOLERANCE_METERS = 150;
    private static final String RESOURCE = "/warsaw.json.gz";

    private final GazetteerFile file;

    public Gazetteer(ObjectMapper objectMapper) {
        try (InputStream stream = new GZIPInputStream(Gazetteer.class.getResourceAsStream(RESOURCE))) {
            this.file = objectMapper.readValue(stream, GazetteerFile.class);
        } catch (IOException | NullPointerException e) {
            throw new IllegalStateException("Cannot read " + RESOURCE, e);
        }
    }

    public String source() {
        return file.source();
    }

    List<GazetteerFile.District> districts() {
        return file.districts();
    }

    List<GazetteerFile.Street> streets() {
        return file.streets();
    }

    public List<String> quarterNames(String district) {
        return file.districts().stream().filter(entry -> entry.name().equals(district))
                .flatMap(entry -> entry.quarters().stream()).map(GazetteerFile.Quarter::name).sorted().toList();
    }

    /**
     * The quarter (and its district) a point lies in, or the nearest one within {@link #EDGE_TOLERANCE_METERS}.
     */
    public Optional<Place> at(Geo geo) {
        record Candidate(GazetteerFile.District district, GazetteerFile.Quarter quarter, double meters) {
        }
        Optional<Candidate> nearest = file.districts().stream()
                .flatMap(district -> district.quarters().stream()
                        .map(quarter -> new Candidate(district, quarter, Rings.metersOutside(quarter.rings(), geo))))
                .min(Comparator.comparingDouble(Candidate::meters));
        if (nearest.isPresent() && nearest.get().meters() <= EDGE_TOLERANCE_METERS) {
            return Optional.of(new Place(nearest.get().district().name(), nearest.get().quarter().name()));
        }
        return file.districts().stream().filter(district -> Rings.containsAny(district.rings(), geo)).findFirst()
                .map(district -> new Place(district.name(), null));
    }

    /**
     * 0 inside the district, else the distance to its outline; unknown district: infinity.
     */
    public double metersOutside(String district, Geo geo) {
        return file.districts().stream().filter(entry -> entry.name().equals(district)).findFirst()
                .map(entry -> Rings.metersOutside(entry.rings(), geo)).orElse(Double.MAX_VALUE);
    }
}
