package ddns.wadosm.groomlet.enrich;

import ddns.wadosm.groomlet.parse.Texts;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Yes/no facts and the floor, found by keyword in the normalized offer text ({@link Texts#normalize}: lower case,
 * no diacritics, words separated by single spaces), and the floor and building type stated by the portal's own fields.
 * Rules were tuned on 52 hand-labelled offers and checked against what a language model quoted from 767 offers.
 */
final class KeywordFacts {

    static final String YES = "tak";
    static final String NO = "nie";
    static final String FLOOR = "floor";
    static final String RESIDENTIAL = "residential";

    /**
     * @param value    "tak"/"nie", or a floor label ({@link OfferFacts.Floor#label()})
     * @param evidence the words it was found in
     */
    record Found(String value, String evidence) {
    }

    private record Rule(String value, Pattern pattern) {

        static Rule of(String value, String regex) {
            return new Rule(value, Pattern.compile(regex));
        }
    }

    private static final String NEGATION = "(?:brak|bez|nie ma|nie posiada|nie posiadaja|nie jest)\\s+(?:\\w+\\s+){0,2}";
    /** Facilities of the building, not of the unit: "toalety w częściach wspólnych", "toaleta poza lokalem". */
    private static final String SHARED = "(?:wspoln|na korytarzu|w korytarzu|poza lokalem|w czesciach wspolnych|na pietrze)";
    private static final String NOT_SHARED = "(?!\\w* .{0,70}" + SHARED + ")";
    private static final int EVIDENCE_MARGIN = 30;

    /** Field: rules in order, the first match wins. */
    private static final Map<String, List<Rule>> DETECTORS = new LinkedHashMap<>();

    static {
        DETECTORS.put("shopWindow", List.of(Rule.of(NO, saidNo("witryn")), Rule.of(YES, "witryn|okna wystawow|wystawow")));
        DETECTORS.put("water", List.of(Rule.of(NO, saidNo("(wod|umywal)")),
                Rule.of(YES, "(?<!kawa )(?<!herbata i )(?<!herbata )\\bwod[ayz]?\\b(?! w cenie)(?! mineraln)|\\bwode\\b|wod kan|umywal|zlew|"
                        + "\\blazienk" + NOT_SHARED + "|(?<!bez )(?<!brak )(?<!nie ma )prysznic(?!\\w* brak)" + NOT_SHARED)));
        DETECTORS.put("sewage", List.of(Rule.of(NO, saidNo("(kanaliz|wc)")),
                Rule.of(YES, "kanaliz|wod kan|odplyw|\\bwc\\b(?! .{0,70}" + SHARED + ")|toalet" + NOT_SHARED + "|\\blazienk" + NOT_SHARED)));
        DETECTORS.put("toilet", List.of(
                Rule.of(NO, "(toalet|\\bwc\\b|lazienk)\\w* .{0,70}" + SHARED + "|wspoln\\w* .{0,30}(toalet|lazienk|\\bwc\\b)|"
                        + "dostep\\w* do .{0,30}(toalet|lazienk)|" + saidNo("(wc|toalet|lazienk)")),
                Rule.of(YES, "\\bwc\\b|toalet|\\blazienk|pomieszczen\\w* sanitarn\\w* [1-9]|czesc\\w* sanitarn|wezel sanitarn")));
        // Air conditioning or mechanical ventilation: one "yes" is enough
        DETECTORS.put("ventilation", List.of(
                Rule.of(YES, "(?<!brak )(?<!bez )(?<!nie ma )(?<!nie posiada )(?<!nie jest )klimatyz\\w*\\b(?! ?:? ?(nie|brak|niedostep\\w*)\\b)|(?<!brak )(?<!bez )wentylac\\w* (mechaniczn|wymuszon)\\w*\\b(?! ?:? ?nie\\b)|wyciag(?! kuchenn)|rekuperac"),
                Rule.of(NO, saidNo("(klimaty|wentyl)"))));
        DETECTORS.put("parking", List.of(Rule.of(NO, saidNo("(parking|miejsc\\w* (postoj|parking))")),
                Rule.of(YES, "parking|miejsc\\w* (postoj|parkingow|do parkowania)|garaz|parkowani")));
        DETECTORS.put("streetEntrance", List.of(
                Rule.of(NO, "wejsci\\w* (do (lokalu|biura) )?(przez|ze?) (wspoln\\w* )?(klatk|korytarz|czesc|recepcj|hol)|przez czesci wspolne|"
                        + "wejscie w oficynie"),
                Rule.of(YES, "wejsci\\w* (bezposrednio )?(z|od) (ulicy|chodnika|frontu|zewnatrz)|(osobn|niezalezn|samodzieln)\\w* wejsci|"
                        + "bezposrednio z ulicy|wejsciem od ulicy|bezposrednim wejsciem")));
        // The unit's own building, not "okolica licznych budynków mieszkalnych" or a mall nearby
        DETECTORS.put(RESIDENTIAL, List.of(
                Rule.of(YES, "w bloku|\\bblok\\b|kamienic\\w*\\b(?! biurow)|budyn(ek|ku|kiem) mieszkaln|mieszkalno|mieszkania nad|"
                        + "nad lokalem mieszka|apartamentow(iec|ca|cu)|wspolnot\\w* mieszkan|budyn\\w* wielorodzinn"),
                Rule.of(NO, "kamienic\\w* biurow|\\bbiurow(iec|ca|cu)\\b|budyn(ek|ku|kiem) biurow|w budynku biurowym|kompleks\\w* biurow|"
                        + "\\bpawilon|(w|na parterze|na terenie) centrum handlow|w galerii")));
        DETECTORS.put("noSteps", List.of(Rule.of(YES, "bez schodow|bez barier|niepelnospraw|na poziomie chodnika|wozk"), Rule.of(NO, "schod")));
    }

    private static final String ORDINAL_SUFFIX = "(?: ?(?:tym|ym|im|ty|te|go))?";
    private static final String STOREY = " ?(pietr|pietrz)";
    private static final List<Rule> FLOOR_TEXT = List.of(
            Rule.of("kilka", "(parter i (1|i|pierwsz)|dwupoziomow|dwukondygnac|na dwoch poziomach)"),
            Rule.of("suterena", "suteren|przyziem|poziom\\w* -1|w piwnicy"),
            Rule.of("wysoki parter", "wysoki\\w* parter"),
            Rule.of("parter", "\\bparter\\b(?! ?/)|\\bparter(?=\\d)|na parterze|parterow"),
            Rule.of("1", "\\b(1|i|pierwsz\\w*)(?: ?(?:szym|ym|wszym))?" + STOREY + "|pietro ?1\\b"),
            Rule.of("2", "\\b(2|ii|drug\\w*)" + ORDINAL_SUFFIX + STOREY),
            Rule.of("3", "\\b(3|iii|trzeci\\w*)" + ORDINAL_SUFFIX + STOREY),
            Rule.of("4+", "\\b([4-9]|1\\d|iv|v|vi|vii|viii|ix|x|czwart\\w*|piat\\w*|szost\\w*|siodm\\w*|osm\\w*|dziewiat\\w*|dziesiat\\w*|"
                    + "jedenast\\w*|dwunast\\w*|trzynast\\w*|czternast\\w*|pietnast\\w*|szesnast\\w*|siedemnast\\w*|osiemnast\\w*|"
                    + "dziewietnast\\w*|dwudziest\\w*)" + ORDINAL_SUFFIX + STOREY));
    /** Storeys of the building ("4-piętrowy budynek", "liczba pięter 5"), not of the unit. */
    private static final Pattern BUILDING_STOREYS = Pattern.compile(
            "\\b\\d+ ?(pietrow|pietrowy|pietrowym|pietrowego|kondygnac\\w*)\\b|budyn\\w* \\d+ ?pietr\\w*|liczba pieter \\d+");
    /** "Piętro: 2" in the description, as a portal field would say it; not a list of other units ("1 piętro 45 m2"). */
    private static final Pattern STATED_FLOOR = Pattern.compile("\\bpietro (\\d{1,2}|parter)\\b(?!(?: \\d+)? m2?\\b| pokoj| osob)");
    /** Words that tie a storey to the unit itself, not to the reception or the building. */
    private static final Pattern UNIT_ANCHOR = Pattern.compile("(lokal|biur|pomieszczen|polozon|usytuowan|znajduj|mieszcz)\\w*\\W+(\\w+\\W+){0,8}$");
    private static final int ANCHOR_WINDOW = 80;
    private static final Pattern LEADING_NUMBER = Pattern.compile("(\\d+)");
    private static final int HIGH_FLOOR = 4;
    private static final List<String> FLOOR_ATTRIBUTES = List.of("Piętro", "Poziom", "Kondygnacja");
    private static final String BUILDING_ATTRIBUTE = "Typ budynku";
    private static final List<String> RESIDENTIAL_BUILDINGS = List.of("blok", "kamienic", "apartamentow", "dom");
    private static final List<String> OTHER_BUILDINGS = List.of("biurow", "pawilon", "hal", "handlow");
    private static final Pattern REAL_DRAIN = Pattern.compile("kanaliz|odplyw");

    private KeywordFacts() {
    }

    /** "Brak klimatyzacji", or "Klimatyzacja: Nie" in a portal's parameter list. */
    private static String saidNo(String stem) {
        return NEGATION + stem + "|\\b" + stem + "\\w* ?:? ?(nie|brak|niedostep\\w*)\\b";
    }

    /**
     * Facts found in the text, the portal's own fields winning over the text.
     */
    static Map<String, Found> of(String text, Map<String, String> attributes) {
        Map<String, Found> found = inText(text);
        found.putAll(fromParameters(attributes));
        return found;
    }

    static Map<String, Found> inText(String text) {
        String normalized = Texts.normalize(text);
        Map<String, Found> found = new LinkedHashMap<>();
        DETECTORS.forEach((field, rules) -> rules.stream()
                .map(rule -> match(rule, normalized))
                .flatMap(Optional::stream)
                .findFirst()
                .ifPresent(fact -> found.put(field, fact)));
        floor(normalized).ifPresent(floor -> found.put(FLOOR, new Found(floor, "tekst")));
        // Shared toilets say nothing about a drain in the unit
        if (Optional.ofNullable(found.get("toilet")).filter(toilet -> toilet.value().equals(NO)).isPresent()
                && Optional.ofNullable(found.get("sewage")).filter(sewage -> !REAL_DRAIN.matcher(sewage.evidence()).find()).isPresent()) {
            found.remove("sewage");
        }
        return found;
    }

    /**
     * The unit's storey: a stated "Piętro: N" wins; else the only storey mentioned; else the only one (or the first
     * one) tied to the unit by {@link #UNIT_ANCHOR}. Several unrelated storeys leave it unknown.
     */
    private static Optional<String> floor(String normalized) {
        String text = BUILDING_STOREYS.matcher(normalized).replaceAll(" ");
        Set<String> floors = new HashSet<>();
        Set<String> anchored = new HashSet<>();
        int firstAt = Integer.MAX_VALUE;
        String firstAnchored = null;
        for (Rule rule : FLOOR_TEXT) {
            Matcher matcher = rule.pattern().matcher(text);
            while (matcher.find()) {
                floors.add(rule.value());
                if (UNIT_ANCHOR.matcher(text.substring(Math.max(0, matcher.start() - ANCHOR_WINDOW), matcher.start())).find()) {
                    anchored.add(rule.value());
                    if (matcher.start() < firstAt) {
                        firstAt = matcher.start();
                        firstAnchored = rule.value();
                    }
                }
            }
        }
        for (Set<String> values : List.of(floors, anchored)) {
            if (values.contains("wysoki parter")) {
                values.remove("parter");
            }
        }
        if (floors.contains("kilka")) {
            floors = Set.of("kilka");
        }
        Matcher stated = STATED_FLOOR.matcher(normalized);
        Optional<String> statedFloor = stated.find() ? floorValue(stated.group(1)) : Optional.empty();
        if (statedFloor.isPresent()) {
            return statedFloor;
        }
        Set<String> chosen = floors.size() == 1 ? floors : anchored;
        if (chosen.size() == 1) {
            return Optional.of(chosen.iterator().next());
        }
        return chosen.size() > 1 ? Optional.ofNullable(firstAnchored) : Optional.empty();
    }

    /**
     * A portal's floor value: "parter", "2", "Parter/4", "suterena", "-1", "wysoki parter", "10".
     */
    static Optional<String> floorValue(String raw) {
        String normalized = Texts.normalize(raw);
        if (normalized.isEmpty()) {
            return Optional.empty();
        }
        String first = raw.contains("/") ? Texts.normalize(raw.substring(0, raw.indexOf('/'))) : normalized.split(" ")[0];
        if (first.contains("suteren") || first.contains("piwnic") || first.equals("1 pietro podziemne") || raw.strip().startsWith("-")) {
            return Optional.of("suterena");
        }
        if (normalized.contains("wysoki parter")) {
            return Optional.of("wysoki parter");
        }
        if (first.startsWith("parter")) {
            return Optional.of("parter");
        }
        Matcher number = LEADING_NUMBER.matcher(first);
        if (number.lookingAt()) {
            int storey = Integer.parseInt(number.group(1));
            return Optional.of(storey == 0 ? "parter" : storey >= HIGH_FLOOR ? "4+" : String.valueOf(storey));
        }
        return Optional.empty();
    }

    static Map<String, Found> fromParameters(Map<String, String> attributes) {
        Map<String, Found> facts = new LinkedHashMap<>();
        FLOOR_ATTRIBUTES.stream().filter(key -> !Texts.isBlank(attributes.get(key)))
                .forEach(key -> floorValue(attributes.get(key)).ifPresent(floor -> facts.put(FLOOR, new Found(floor, key + ": " + attributes.get(key)))));
        String building = Texts.normalize(attributes.get(BUILDING_ATTRIBUTE));
        String evidence = BUILDING_ATTRIBUTE + ": " + attributes.get(BUILDING_ATTRIBUTE);
        if (RESIDENTIAL_BUILDINGS.stream().anyMatch(building::contains) && !building.isEmpty()) {
            facts.put(RESIDENTIAL, new Found(YES, evidence));
        } else if (OTHER_BUILDINGS.stream().anyMatch(building::contains) && !building.isEmpty()) {
            facts.put(RESIDENTIAL, new Found(NO, evidence));
        }
        return facts;
    }

    private static Optional<Found> match(Rule rule, String text) {
        Matcher matcher = rule.pattern().matcher(text);
        return matcher.find() ? Optional.of(new Found(rule.value(), around(text, matcher))) : Optional.empty();
    }

    private static String around(String text, Matcher matcher) {
        return text.substring(Math.max(0, matcher.start() - EVIDENCE_MARGIN), Math.min(text.length(), matcher.end() + EVIDENCE_MARGIN));
    }
}
