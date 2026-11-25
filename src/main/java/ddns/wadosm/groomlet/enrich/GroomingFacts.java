package ddns.wadosm.groomlet.enrich;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Facts that matter for a grooming salon, found on base forms of words ({@link PolishWords}, {@link Phrase}), so any
 * inflection counts: heating and hot water and what supplies them, the floor covering, air conditioning, a shower or
 * floor drain, whether animals are welcome, and grooming or pets mentioned at all (a past groomer, a vet, "idealny na
 * salon dla psów").
 */
final class GroomingFacts {

    static final String HEATING = "heating";
    static final String HOT_WATER = "hotWater";
    static final String FLOORING = "flooring";
    static final String AIR_CONDITIONING = "airConditioning";
    static final String BATH_POINT = "bathPoint";
    static final String ANIMALS = "animals";
    static final String GROOMING = "grooming";

    static final String CENTRAL = "central";
    static final String ELECTRIC = "electric";
    static final String GAS = "gas";
    static final String OTHER = "other";
    static final String TILES = "tiles";
    static final String VINYL = "vinyl";
    static final String CARPET = "carpet";
    static final String WOOD = "wood";
    static final String PANELS = "panels";
    static final String ALLOWED = "allowed";
    static final String BANNED = "banned";

    private static final int EVIDENCE_WORDS = 4;

    /** Words that name what heats: the first one near "ogrzewanie" or "ciepła woda" gives the source. */
    private static final Map<String, String> SOURCES = new LinkedHashMap<>();

    static {
        List.of("miejski", "siec", "sieciowy", "centralny", "mpec", "veolia", "cieplownia", "cieplowniczy", "wodociag")
                .forEach(word -> SOURCES.put(word, CENTRAL));
        List.of("elektryczny", "konwektor", "konwektorowy", "bojler", "przeplywowy")
                .forEach(word -> SOURCES.put(word, ELECTRIC));
        List.of("gazowy", "gaz", "junkers", "piecyk", "dwufunkcyjny").forEach(word -> SOURCES.put(word, GAS));
        List.of("inny", "wlasny", "olejowy", "pompa", "kominek", "weglowy").forEach(word -> SOURCES.put(word, OTHER));
    }

    /** Where the description of a heat source ends: "koszty ogrzewania i energii elektrycznej" is not electric heating. */
    private static final Set<String> SOURCE_STOP = Set.of("i", "oraz", "a", "energia", "media", "koszt", "oplata", "woda", "swiatlo");
    private static final int SOURCE_AFTER = 3;
    /** Adjectives that name the source right before the word: "centralne ogrzewanie", "elektryczny podgrzewacz". */
    private static final Set<String> SOURCE_ADJECTIVES = Set.of("centralny", "miejski", "sieciowy", "elektryczny", "gazowy", "olejowy");
    /** "Energia elektryczna, c.o." lists costs: that adjective belongs to the energy, not to the heating. */
    private static final Set<String> NOT_OF_THE_HEATING = Set.of("energia", "instalacja", "licznik", "zasilanie", "przylacze");
    private static final List<Phrase> HEATING_WORDS = phrases("ogrzewanie|ogrzewac|grzewczy|ogrzewany|grzejnik|piec|kociol", "c o",
            "co ~1 miejski|sieciowy|gazowy");
    private static final List<Phrase> HOT_WATER_WORDS = phrases("cieply woda", "cwu", "c w u", "bojler", "podgrzewacz*", "przeplywowy");

    /** Floor coverings by kind; vinyl ("wykładzina PCV") before carpet ("wykładzina"). */
    private static final Map<String, List<Phrase>> FLOORS = new LinkedHashMap<>();

    static {
        FLOORS.put(TILES, phrases("plytka|plytki|gres|gresowy|terakota|terakotowy|ceramiczny|ceramika"));
        // "PCV" and "winyl" alone are usually the windows
        FLOORS.put(VINYL, phrases("linoleum|gumoleum|tarket|lvt", "wykladzina ~1 obiektowy|rulonowy|pcv|winylowy",
                "podloga|posadzka ~2 pcv|winyl|winylowy|vinyl", "panel ~0 pcv|winyl|winylowy|vinyl", "pcv|winylowy|winyl ~1 podloga|posadzka|panel"));
        FLOORS.put(CARPET, phrases("wykladzina|dywanowy"));
        FLOORS.put(WOOD, phrases("parkiet|deska ~1 podlogowy|barlinecki|debowy", "drewniany ~1 podloga|posadzka", "podloga ~1 drewniany"));
        FLOORS.put(PANELS, phrases("panel ~1 podlogowy|laminowany", "panel ~2 podloga|posadzka", "podloga|posadzka ~2 panel"));
    }

    /** Tiles on the wall ("glazura", "płytki na ścianach") are not a tiled floor. */
    private static final Set<String> WALL = Set.of("sciana", "scienny", "glazura");
    private static final int WALL_WINDOW = 3;
    /** Nor are carpet tiles: "wykładzina dywanowa w płytkach". */
    private static final Set<String> CARPET_WORDS = Set.of("dywanowy", "wykladzina");
    private static final String IN = "w";
    /** "Na podłodze panele, okna PCV": the PCV is the windows'. */
    private static final Set<String> WINDOWS = Set.of("okno", "okienny", "stolarka", "rura", "parapet");
    /** A shower or bath of the building's gym or shared areas, not of the unit. */
    private static final Set<String> NOT_THE_UNIT = Set.of("silownia", "fitness", "wspolny", "rowerzysta", "rower", "rowerownia", "pracownik");
    /** "Prysznice" in the plural are the building's (for cyclists, in the gym). */
    private static final Set<String> PLURAL_SHOWERS = Set.of("prysznice", "prysznicami", "prysznicow", "natryski");
    /** The neighbourhood, not the unit: "w sąsiedztwie gabinetu weterynaryjnego". */
    private static final Set<String> NEARBY = Set.of("sasiedztwo", "okolica", "poblize", "obok", "blisko", "niedaleko", "sasiad", "pobliski",
            "minuta", "spacer");
    /** Wide: "W pobliżu: Lidl, bank, apteka, fryzjer, weterynarz" lists many places after it. */
    private static final int NEARBY_WINDOW = 25;
    /** A suggestion ("idealny pod pielęgnację psów") closer than a neighbourhood word: the unit, not the neighbours. */
    private static final Set<String> SUGGESTION = Set.of("idealny", "nadawac", "przeznaczenie", "polecac", "sprawdzic", "doskonaly", "swietny",
            "dzialalnosc", "prowadzic", "byly", "dawny", "wczesniej", "obecnie");
    private static final int NOT_THE_UNIT_WINDOW = 4;

    private static final List<Phrase> AIR_CONDITIONING_WORDS = phrases("klimatyzacja|klimatyzowany|klimatyzator|klimatyzowac");
    private static final List<Phrase> BATH_WORDS = phrases("prysznic|prysznicowy|brodzik|wanna|natrysk", "odplyw ~2 podloga|posadzka|liniowy",
            "kratka ~1 sciekowy|odplywowy");
    private static final String ANIMAL = "zwierze|pies|kot|pupil|czworonog|psi";
    private static final List<Phrase> ANIMALS_ALLOWED = phrases(ANIMAL + " ~3 mile|akceptowac|akceptowany|dozwolony|przyjazny|zgoda",
            "przyjazny ~2 " + ANIMAL, "mozliwosc ~1 wprowadzac|wprowadzenie|przyprowadzac ~1 " + ANIMAL, "pet ~1 friendly", "dog ~1 friendly");
    private static final List<Phrase> ANIMALS_BANNED = phrases("zakaz ~3 " + ANIMAL, "nie ~1 zgadzac|akceptowac|wpuszczac|dopuszczac ~3 " + ANIMAL,
            "bez ~1 " + ANIMAL, ANIMAL + " ~1 niedozwolony|zabroniony|wykluczony", "nie ~2 zgoda ~2 " + ANIMAL, "nie ~0 dla ~3 " + ANIMAL);
    private static final List<Phrase> GROOMING_WORDS = phrases("grooming*",
            "salon|gabinet|strzyzenie|strzyc|kapiel|fryzjer|fryzjerski|pielegnacja|spa|hotel|przedszkole|sklep ~3 " + ANIMAL,
            "weterynarz|weterynaryjny|behawiorysta", "sklep ~1 zoologiczny", "pet ~1 shop");

    private GroomingFacts() {
    }

    /** Each fact with what was found; several values only for the floor covering. */
    static Map<String, List<KeywordFacts.Found>> of(String text) {
        List<PolishWords.Word> words = PolishWords.of(text);
        Map<String, List<KeywordFacts.Found>> facts = new LinkedHashMap<>();
        source(words, HEATING_WORDS).ifPresent(found -> facts.put(HEATING, List.of(found)));
        source(words, HOT_WATER_WORDS).ifPresent(found -> facts.put(HOT_WATER, List.of(found)));
        List<KeywordFacts.Found> floors = floors(words);
        if (!floors.isEmpty()) {
            facts.put(FLOORING, floors);
        }
        yesNo(words, AIR_CONDITIONING_WORDS).ifPresent(found -> facts.put(AIR_CONDITIONING, List.of(found)));
        firstNotNegated(words, BATH_WORDS, true).filter(match -> !PLURAL_SHOWERS.contains(words.get(match.start()).text()))
                .map(match -> found(KeywordFacts.YES, words, match))
                .ifPresent(found -> facts.put(BATH_POINT, List.of(found)));
        firstAnywhere(words, ANIMALS_BANNED).map(match -> found(BANNED, words, match))
                .or(() -> firstNotNegated(words, ANIMALS_ALLOWED, false).map(match -> found(ALLOWED, words, match)))
                .ifPresent(found -> facts.put(ANIMALS, List.of(found)));
        matches(words, GROOMING_WORDS).stream()
                .filter(match -> !Phrase.negated(words, match) && !inTheNeighbourhood(words, match))
                .findFirst().map(match -> found(KeywordFacts.YES, words, match))
                .ifPresent(found -> facts.put(GROOMING, List.of(found)));
        return facts;
    }

    /** The first heat source named next to one of these words ("ogrzewanie miejskie", "elektryczny bojler"); not "brak ogrzewania". */
    private static Optional<KeywordFacts.Found> source(List<PolishWords.Word> words, List<Phrase> anchors) {
        for (Phrase.Match match : matches(words, anchors)) {
            Optional<String> named = Phrase.negated(words, match) ? Optional.empty() : sourceAround(words, match);
            if (named.isPresent()) {
                return Optional.of(found(named.get(), words, match));
            }
        }
        return Optional.empty();
    }

    /** An adjective right before the word wins ("centralnego ogrzewania, elektryczności"), then the words after it. */
    private static Optional<String> sourceAround(List<PolishWords.Word> words, Phrase.Match match) {
        int before = match.start() - 1;
        if (before >= 0 && SOURCE_ADJECTIVES.stream().anyMatch(words.get(before)::is)
                && (before == 0 || NOT_OF_THE_HEATING.stream().noneMatch(words.get(before - 1)::is))) {
            return sourceOf(words.get(before));
        }
        for (int i = match.start(); i < Math.min(words.size(), match.end() + SOURCE_AFTER); i++) {
            Optional<String> source = sourceOf(words.get(i));
            if (source.isPresent()) {
                return source;
            }
            if (i >= match.end() && SOURCE_STOP.stream().anyMatch(words.get(i)::is)) {
                break;
            }
        }
        return Optional.empty();
    }

    private static Optional<String> sourceOf(PolishWords.Word word) {
        return word.lemmas().stream().map(SOURCES::get).filter(Objects::nonNull).findFirst();
    }

    private static List<KeywordFacts.Found> floors(List<PolishWords.Word> words) {
        List<KeywordFacts.Found> found = new ArrayList<>();
        Set<Integer> used = new LinkedHashSet<>();
        FLOORS.forEach((kind, phrases) -> matches(words, phrases).stream()
                .filter(match -> used.stream().noneMatch(index -> index >= match.start() && index < match.end()))
                .filter(match -> !Phrase.negated(words, match))
                .filter(match -> !kind.equals(TILES) || !near(words, match, WALL, WALL_WINDOW) && !carpetTiles(words, match))
                .filter(match -> !kind.equals(VINYL) || words.subList(match.start(), match.end()).stream().noneMatch(word -> WINDOWS.stream().anyMatch(word::is)))
                .findFirst()
                .ifPresent(match -> {
                    found.add(found(kind, words, match));
                    for (int i = match.start(); i < match.end(); i++) {
                        used.add(i);
                    }
                }));
        return found;
    }

    private static Optional<KeywordFacts.Found> yesNo(List<PolishWords.Word> words, List<Phrase> phrases) {
        List<Phrase.Match> all = matches(words, phrases);
        return all.stream().filter(match -> !Phrase.negated(words, match)).findFirst().map(match -> found(KeywordFacts.YES, words, match))
                .or(() -> all.stream().findFirst().map(match -> found(KeywordFacts.NO, words, match)));
    }

    private static Optional<Phrase.Match> firstNotNegated(List<PolishWords.Word> words, List<Phrase> phrases, boolean inTheUnit) {
        return matches(words, phrases).stream()
                .filter(match -> !Phrase.negated(words, match))
                .filter(match -> !inTheUnit || !near(words, match, NOT_THE_UNIT, NOT_THE_UNIT_WINDOW))
                .findFirst();
    }

    private static Optional<Phrase.Match> firstAnywhere(List<PolishWords.Word> words, List<Phrase> phrases) {
        return matches(words, phrases).stream().findFirst();
    }

    private static boolean carpetTiles(List<PolishWords.Word> words, Phrase.Match match) {
        int at = match.start();
        return at >= 2 && words.get(at - 1).is(IN) && CARPET_WORDS.stream().anyMatch(words.get(at - 2)::is);
    }

    /** The closest of a neighbourhood word and a suggestion word before the match decides. */
    private static boolean inTheNeighbourhood(List<PolishWords.Word> words, Phrase.Match match) {
        for (int i = match.start() - 1; i >= Math.max(0, match.start() - NEARBY_WINDOW); i--) {
            PolishWords.Word word = words.get(i);
            if (SUGGESTION.stream().anyMatch(word::is)) {
                return false;
            }
            if (NEARBY.stream().anyMatch(word::is)) {
                return true;
            }
        }
        return false;
    }

    private static boolean near(List<PolishWords.Word> words, Phrase.Match match, Set<String> lemmas, int window) {
        for (int i = Math.max(0, match.start() - window); i < Math.min(words.size(), match.end() + window); i++) {
            if (lemmas.stream().anyMatch(words.get(i)::is)) {
                return true;
            }
        }
        return false;
    }

    /** Every match of the phrases, in text order. */
    private static List<Phrase.Match> matches(List<PolishWords.Word> words, List<Phrase> phrases) {
        return phrases.stream().flatMap(phrase -> phrase.find(words).stream())
                .sorted(Comparator.comparingInt(Phrase.Match::start)).toList();
    }

    private static KeywordFacts.Found found(String value, List<PolishWords.Word> words, Phrase.Match match) {
        String evidence = words.subList(Math.max(0, match.start() - EVIDENCE_WORDS), Math.min(words.size(), match.end() + EVIDENCE_WORDS))
                .stream().map(PolishWords.Word::text).collect(Collectors.joining(" "));
        return new KeywordFacts.Found(value, evidence);
    }

    private static List<Phrase> phrases(String... sources) {
        return Arrays.stream(sources).map(Phrase::of).toList();
    }
}
