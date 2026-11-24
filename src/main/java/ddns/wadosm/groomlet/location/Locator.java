package ddns.wadosm.groomlet.location;

import ddns.wadosm.groomlet.parse.Texts;
import ddns.wadosm.groomlet.source.Geo;
import ddns.wadosm.groomlet.source.Listing;
import ddns.wadosm.groomlet.source.SearchScope;
import jakarta.inject.Singleton;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Labels an offer with its district, quarter and street, from (in this order):
 * <ol>
 *     <li>the portal's precise pin: the quarter whose outline holds it;</li>
 *     <li>the title and address: names of quarters and districts anywhere; streets only where they read as an address
 *     ("ul. Puławska", "przy Wałbrzyskiej", "Puławska 145", or a whole comma-separated part of the address field or of the
 *     title after its first comma). A street name alone
 *     in a sentence is too often a plain word ("Prosta", "Polna");</li>
 *     <li>the description, for Mokotów and Ursynów only: their quarters and districts, and their streets after "ul."
 *     and the like. A description says where the place is less reliably ("10 minut od Mokotowa"), so it only labels
 *     offers whose heading says nothing, and never places an offer in another district;</li>
 *     <li>the district search of the portal that found it.</li>
 * </ol>
 */
@Singleton
public class Locator {

    /** Words after which a street name is an address. */
    private static final Set<String> STREET_PREFIXES = Set.of("ul", "ulica", "ulicy", "ulice", "al", "aleja", "alei", "aleje", "alejach",
            "pl", "plac", "placu", "rondo", "rondzie", "skwer", "skwerze", "os", "osiedle", "osiedlu", "przy", "bulwar", "most", "moscie");
    /** Type words that start some street names in OpenStreetMap ("aleja Niepodległości"); texts often drop them. */
    private static final Set<String> NAME_TYPES = Set.of("aleja", "aleje", "alejka", "plac", "rondo", "skwer", "bulwar", "most", "osiedle", "park", "ulica");
    /** At most this many words between "ul." and the name ("ul. gen. Józefa Bema"). */
    private static final int PREFIX_GAP = 2;
    /** Surname-only form ("ul. Piłsudskiego" for "Józefa Piłsudskiego") for names of at least two words, last this long. */
    private static final int MIN_SURNAME_LENGTH = 4;
    /**
     * Quarters named with a common word: only an address field or "osiedle X" names them. "Las" (Wawer) would catch "las
     * Kabacki", "Koło" any "koło metra".
     */
    private static final Set<String> COMMON_WORD_QUARTERS = Set.of("las", "kolo", "zacisze", "lotnisko", "pyry", "ruda", "piaski",
            "filtry", "centrum", "sady", "brzeziny", "zielona", "kawenczyn", "szamoty", "wyczolki", "port praski", "stara milosna");
    /**
     * Words of every address ("Warszawa, mazowieckie") that end some street names ("21 Pułku Piechoty Dzieci Warszawy"):
     * never a street on their own.
     */
    private static final Set<String> NOT_A_STREET_ALONE = Stream.of("warszawa", "polska", "mazowieckie", "mazowsze")
            .flatMap(word -> NameForms.wordForms(word).stream()).collect(Collectors.toSet());
    private static final Pattern HOUSE_NUMBER = Pattern.compile("\\d+[a-z]?");
    private static final Pattern ADDRESS_PARTS = Pattern.compile("[,;/()|]");

    private final Gazetteer gazetteer;
    private final List<String> targets;
    private final NameIndex<Place> places = new NameIndex<>();
    private final NameIndex<GazetteerFile.Street> streets = new NameIndex<>();

    public Locator(Gazetteer gazetteer) {
        this.gazetteer = gazetteer;
        this.targets = Arrays.stream(SearchScope.values()).map(SearchScope::district).filter(Objects::nonNull).toList();
        for (GazetteerFile.District district : gazetteer.districts()) {
            places.addAllForms(district.name(), new Place(district.name(), null));
            district.quarters().forEach(quarter -> places.addAllForms(quarter.name(), new Place(district.name(), quarter.name())));
        }
        // A one-word form that is also a district or quarter ("Ursynów" from "Pętla CH Ursynów") is that place, not the street
        Set<List<String>> placeNames = gazetteer.districts().stream()
                .flatMap(district -> Stream.concat(Stream.of(district.name()), district.quarters().stream().map(GazetteerFile.Quarter::name)))
                .flatMap(name -> NameForms.of(name).stream()).collect(Collectors.toSet());
        for (GazetteerFile.Street street : gazetteer.streets()) {
            streetForms(street.name()).stream().filter(words -> words.size() > 1 || !placeNames.contains(words))
                    .forEach(words -> streets.add(words, street));
        }
    }

    /** The districts the salon may be in. */
    public List<String> targets() {
        return targets;
    }

    public Location locate(Listing listing) {
        Optional<Location> byPosition = Optional.ofNullable(listing.geo()).filter(Geo::precise).flatMap(this::byPosition);
        Location heading = byHeading(listing);
        if (byPosition.isPresent()) {
            Place place = new Place(byPosition.get().district(), byPosition.get().quarter());
            return byPosition.get().withStreet(streetIn(heading, place));
        }
        if (heading.known()) {
            return heading;
        }
        Optional<String> portal = Optional.ofNullable(listing.scope()).map(SearchScope::district);
        return byDescription(listing, portal)
                .or(() -> portal.map(district -> new Location(district, null, null, List.of(district), Location.Basis.PORTAL,
                        "wyszukiwanie portalu: " + district)))
                .orElse(heading);
    }

    private Optional<Location> byPosition(Geo geo) {
        return gazetteer.at(geo).map(place -> new Location(place.district(), place.quarter(), null, List.of(place.district()),
                Location.Basis.POSITION, "pozycja"));
    }

    private static String streetIn(Location heading, Place place) {
        return heading.street() != null && heading.districts().contains(place.district()) ? heading.street() : null;
    }

    private Location byHeading(Listing listing) {
        List<String> title = words(listing.title());
        List<NameIndex.Match<Place>> placeMatches = Stream.concat(addressParts(listing.address()).stream(), Stream.of(title))
                .flatMap(words -> places.find(words).stream().filter(match -> !commonWord(match, words)))
                .toList();
        // Titles often end like an address: "Lokal użytkowy Warszawa Mokotów, Marynarska"
        List<List<String>> titleTail = addressParts(listing.title()).stream().skip(1).toList();
        List<GazetteerFile.Street> streetMatches = Stream.of(
                        addressParts(listing.address()).stream().flatMap(part -> streetsInAddressPart(part).stream()),
                        titleTail.stream().flatMap(part -> streetsInAddressPart(part).stream()),
                        streetsInText(title, true).stream())
                .flatMap(Function.identity())
                .distinct().toList();
        Optional<Place> quarter = placeMatches.stream().map(NameIndex.Match::value).filter(place -> place.quarter() != null).findFirst();
        Optional<Place> district = placeMatches.stream().map(NameIndex.Match::value).filter(place -> place.quarter() == null).findFirst();
        if (quarter.isPresent() || district.isPresent()) {
            Place place = quarter.or(() -> district).orElseThrow();
            Optional<StreetHit> street = streetMatches.stream().map(match -> narrowed(match, place)).flatMap(Optional::stream).findFirst();
            String quarterName = place.quarter() != null ? place.quarter() : street.map(StreetHit::quarter).orElse(null);
            String reason = quarter.map(Place::quarter).or(() -> district.map(Place::district)).orElseThrow()
                    + street.map(hit -> ", ul. " + hit.street().name()).orElse("");
            return new Location(place.district(), quarterName, street.map(hit -> hit.street().name()).orElse(null), List.of(place.district()),
                    Location.Basis.HEADING, reason);
        }
        return streetMatches.stream().findFirst().map(street -> fromStreet(street, Location.Basis.HEADING)).orElse(Location.UNKNOWN);
    }

    private Optional<Location> byDescription(Listing listing, Optional<String> portalDistrict) {
        List<String> description = words(listing.description());
        Predicate<String> allowed = district -> portalDistrict.map(district::equals).orElse(targets.contains(district));
        Optional<Place> place = places.find(description).stream()
                .filter(match -> !commonWord(match, description))
                .map(NameIndex.Match::value)
                .filter(found -> allowed.test(found.district()))
                .min((first, second) -> Boolean.compare(first.quarter() == null, second.quarter() == null));
        if (place.isPresent()) {
            return Optional.of(new Location(place.get().district(), place.get().quarter(), null, List.of(place.get().district()),
                    Location.Basis.DESCRIPTION, "opis: " + Optional.ofNullable(place.get().quarter()).orElse(place.get().district())));
        }
        return streetsInText(description, false).stream()
                .map(street -> fromStreet(street, Location.Basis.DESCRIPTION))
                .filter(location -> !location.districts().isEmpty() && location.districts().stream().allMatch(allowed))
                .findFirst();
    }

    private static Location fromStreet(GazetteerFile.Street street, Location.Basis basis) {
        List<String> districts = street.places().stream().map(GazetteerFile.StreetPlace::district).distinct().toList();
        Set<String> quarters = street.places().stream().map(GazetteerFile.StreetPlace::quarter).filter(Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        String district = districts.size() == 1 ? districts.getFirst() : null;
        String quarter = quarters.size() == 1 ? quarters.iterator().next() : null;
        String prefix = basis == Location.Basis.DESCRIPTION ? "opis: ul. " : "ul. ";
        return new Location(district, quarter, street.name(), districts, basis, prefix + street.name());
    }

    private static Optional<StreetHit> narrowed(GazetteerFile.Street street, Place place) {
        List<GazetteerFile.StreetPlace> inPlace = street.places().stream()
                .filter(streetPlace -> streetPlace.district().equals(place.district())
                        && (place.quarter() == null || place.quarter().equals(streetPlace.quarter())))
                .toList();
        if (inPlace.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new StreetHit(street, inPlace.size() == 1 ? inPlace.getFirst().quarter() : null));
    }

    /**
     * A whole part of the address field ("Puławska 145", "ul. Wałbrzyska") that is a street name.
     */
    private List<GazetteerFile.Street> streetsInAddressPart(List<String> part) {
        List<String> core = part.stream().filter(word -> !STREET_PREFIXES.contains(word) && !HOUSE_NUMBER.matcher(word).matches()).toList();
        return streets.find(core).stream().filter(match -> match.start() == 0 && match.end() == core.size())
                .map(NameIndex.Match::value).toList();
    }

    /**
     * Street names that read as an address: after "ul." and the like, or (in a title) before a house number.
     */
    private List<GazetteerFile.Street> streetsInText(List<String> words, boolean houseNumberCounts) {
        List<NameIndex.Match<Place>> placeNames = places.find(words);
        return streets.find(words).stream()
                .filter(match -> afterPrefix(words, match.start())
                        || houseNumberCounts && match.end() < words.size() && HOUSE_NUMBER.matcher(words.get(match.end())).matches())
                .filter(match -> placeNames.stream().noneMatch(place -> overlaps(place, match)))
                .map(NameIndex.Match::value)
                .toList();
    }

    /** "Północ" of "ul. Jagiellońska, Praga Północ" is part of the district's name, not the street "Grupy AK „Północ”". */
    private static boolean overlaps(NameIndex.Match<?> first, NameIndex.Match<?> second) {
        return first.start() < second.end() && second.start() < first.end();
    }

    private static boolean afterPrefix(List<String> words, int start) {
        for (int i = Math.max(0, start - PREFIX_GAP - 1); i < start; i++) {
            if (STREET_PREFIXES.contains(words.get(i))) {
                return true;
            }
        }
        return false;
    }

    private static boolean commonWord(NameIndex.Match<Place> match, List<String> words) {
        String name = String.join(" ", words.subList(match.start(), match.end()));
        Place place = match.value();
        boolean common = place.quarter() != null && COMMON_WORD_QUARTERS.contains(Texts.normalize(place.quarter()))
                || COMMON_WORD_QUARTERS.contains(name);
        return common && !afterPrefix(words, match.start());
    }

    /**
     * The forms of a street name: as written and inflected, without a leading type word ("aleja", "plac"), and the
     * surname alone for a person's name.
     */
    static List<List<String>> streetForms(String name) {
        List<String> words = List.of(Texts.normalize(name).split(" "));
        List<String> core = !words.isEmpty() && NAME_TYPES.contains(words.getFirst()) && words.size() > 1 ? words.subList(1, words.size()) : words;
        Set<List<String>> forms = new LinkedHashSet<>(NameForms.of(String.join(" ", core)));
        String last = core.getLast();
        if (core.size() >= 2 && last.length() >= MIN_SURNAME_LENGTH && last.chars().allMatch(Character::isLetter)) {
            NameForms.wordForms(last).forEach(form -> forms.add(List.of(form)));
        }
        return forms.stream().filter(form -> form.size() > 1 || !NOT_A_STREET_ALONE.contains(form.getFirst())).toList();
    }

    private static List<List<String>> addressParts(String address) {
        if (Texts.isBlank(address)) {
            return List.of();
        }
        return Arrays.stream(ADDRESS_PARTS.split(address)).map(Locator::words).filter(words -> !words.isEmpty()).toList();
    }

    private static List<String> words(String text) {
        String normalized = Texts.normalize(text);
        return normalized.isEmpty() ? List.of() : List.of(normalized.split(" "));
    }

    private record StreetHit(GazetteerFile.Street street, String quarter) {
    }
}
