package ddns.wadosm.groomlet.zone;

import ddns.wadosm.groomlet.parse.Texts;
import ddns.wadosm.groomlet.source.Geo;
import ddns.wadosm.groomlet.source.Listing;
import ddns.wadosm.groomlet.source.OfferKind;
import io.micronaut.serde.ObjectMapper;
import io.micronaut.serde.annotation.Serdeable;
import jakarta.inject.Singleton;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Where the salon may be: the quarters Służew and Ksawerów of Mokotów, Warsaw, with their official outlines
 * ({@code zone.json}, from OpenStreetMap).
 * <p>
 * An offer with a precise position is in the zone when it lies in one of the areas, or within {@link #MARGIN_METERS}
 * of one (a pin is often placed on the street in front). Without one (many portals give only the street, or the
 * district centre) the text decides:
 * <ul>
 *     <li>a street of the office district next door (Służewiec) in the title or address: out;</li>
 *     <li>a quarter's name, a street of the zone or a nearby metro station anywhere in the title, address or
 *     description: in;</li>
 *     <li>a long street that runs far beyond the zone (Puławska, Niepodległości, Wilanowska) only in the title or
 *     address, not as "near Puławska" in a description.</li>
 * </ul>
 */
@Singleton
public class SearchZone {

    static final double MARGIN_METERS = 100;

    private static final List<Keyword> STRONG = List.of(
            // "Służewiec" (the office district at Domaniewska/Postępu) is a different place
            new Keyword("Służew", Pattern.compile("\\bsluzew(?!iec|c)")),
            new Keyword("Ksawerów", Pattern.compile("\\bksawerow")),
            new Keyword("Wałbrzyska", Pattern.compile("\\bwalbrzysk")),
            new Keyword("Wernyhory", Pattern.compile("\\bwernyhor")),
            new Keyword("Bacha", Pattern.compile("\\bbacha\\b")),
            new Keyword("metro Wilanowska", Pattern.compile("\\bmetr[a-z]* wilanowsk")),
            new Keyword("metro Służew", Pattern.compile("\\bmetr[a-z]* sluzew(?!iec|c)")));

    private static final List<Keyword> WEAK = List.of(
            new Keyword("Puławska", Pattern.compile("\\bpulawsk")),
            new Keyword("Niepodległości", Pattern.compile("\\bniepodleglosci\\b")),
            new Keyword("Wilanowska", Pattern.compile("\\bwilanowsk")));

    /**
     * Streets outside the zone that offers without a precise position name: Służewiec Przemysłowy (its offices often
     * advertise "near metro Wilanowska"), and other parts of Mokotów. Stems in normalized form.
     */
    private static final List<Keyword> OUTSIDE_STREETS = Stream.of("domaniewsk", "marynarsk", "konstruktorsk", "suwak", "postepu",
                    "cybernetyki", "bokserk", "gotarda", "tasmow", "racjonalizacji", "wolosk", "rzymowskiego", "wyscigow", "galaktyczn",
                    "obrzezn", "rakowieck", "lotnikow", "inflanck", "chodkiewicza", "odynca", "bobrowieck", "czerniakowsk",
                    "sobieskiego", "witosa")
            .map(stem -> new Keyword(stem, Pattern.compile("\\b" + stem)))
            .toList();

    private final List<ZoneArea> areas;

    public SearchZone(ObjectMapper objectMapper) {
        try (InputStream stream = SearchZone.class.getResourceAsStream("/zone.json")) {
            this.areas = objectMapper.readValue(stream, ZoneFile.class).areas();
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read zone.json", e);
        }
    }

    public List<ZoneArea> areas() {
        return areas;
    }

    public ZoneMatch evaluate(Listing listing) {
        if (listing.kindOrDefault() == OfferKind.NOTICE) {
            return new ZoneMatch(true, "ogłoszenie miejskie");
        }
        Geo geo = listing.geo();
        if (geo != null && geo.precise()) {
            return byPosition(geo);
        }
        String heading = Texts.normalize(listing.title() + " " + listing.address());
        Optional<String> outside = OUTSIDE_STREETS.stream().filter(street -> street.pattern().matcher(heading).find())
                .map(Keyword::label).findFirst();
        if (outside.isPresent() && keywordMatches(heading, false).isEmpty()) {
            return new ZoneMatch(false, "ulica poza strefą: " + outside.get());
        }
        String description = Texts.normalize(listing.description());
        return keywordMatches(heading, true)
                .or(() -> keywordMatches(description, false))
                .map(keyword -> new ZoneMatch(true, "słowo: " + keyword))
                .orElse(new ZoneMatch(false, "brak słów strefy, brak dokładnej pozycji"));
    }

    /**
     * @param normalizedText text in the form of {@link Texts#normalize}
     * @param includeWeak    also the long streets that extend beyond the zone
     * @return the label of the first keyword found
     */
    public Optional<String> keywordMatches(String normalizedText, boolean includeWeak) {
        return Stream.concat(STRONG.stream(), includeWeak ? WEAK.stream() : Stream.empty())
                .filter(keyword -> keyword.pattern().matcher(normalizedText).find())
                .map(Keyword::label)
                .findFirst();
    }

    public String describe() {
        return areas.stream().map(ZoneArea::name).collect(Collectors.joining(", "));
    }

    private ZoneMatch byPosition(Geo geo) {
        Optional<ZoneArea> inside = areas.stream().filter(area -> area.contains(geo)).findFirst();
        if (inside.isPresent()) {
            return new ZoneMatch(true, "pozycja: " + inside.get().name());
        }
        ZoneArea nearest = areas.stream().min(Comparator.comparingDouble(area -> area.metersToEdge(geo))).orElseThrow();
        long beyond = Math.round(nearest.metersToEdge(geo));
        return beyond <= MARGIN_METERS
                ? new ZoneMatch(true, "pozycja: %d m od granicy %s".formatted(beyond, nearest.name()))
                : new ZoneMatch(false, "pozycja %d m poza strefą %s".formatted(beyond, nearest.name()));
    }

    @Serdeable
    record ZoneFile(String source, List<ZoneArea> areas) {
    }

    private record Keyword(String label, Pattern pattern) {
    }
}
