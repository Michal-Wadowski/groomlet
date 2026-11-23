package ddns.wadosm.groomlet.enrich;

import ddns.wadosm.groomlet.parse.Texts;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * What the unit is or was used for, never what it "could be" used for, and the ad's own sentences that matter for a
 * grooming salon.
 */
final class UseAndNotes {

    /** In a sentence with one of these before the mention, the mention is a suggestion ("idealny na salon kosmetyczny"). */
    private static final Pattern SUGGESTION = Pattern.compile("\\b(idealn\\w*|nadaj\\w* sie|sprawdzi sie|moze byc|mozliw\\w*|odpowiedni\\w*|"
            + "pod dzialalnosc|przeznaczen\\w*|dla firm|na dzialalnosc|polecam\\w* (na|pod)|doskonal\\w* (na|pod|miejsce)|swietn\\w* (na|pod)|"
            + "rozwazyc|dostosowan\\w*|dopasowan\\w*|potencjal)\\b");
    /** "Biuro nieruchomości" is the agency, not the unit. */
    private static final String OFFICE_NOT_UNIT = "(?! ?(nieruchomosci|posrednictwa|rachunkow\\w*|projektow\\w*|podrozy|ksiegow\\w*|tlumacz\\w*|korab|"
            + "ubezpiecze\\w*))";
    private static final List<UseRule> USE_RULES = List.of(
            UseRule.of(OfferFacts.Use.ANIMALS, "\\b(salon\\w* groomersk\\w*|grooming\\w*|gabinet\\w* weterynaryjn\\w*|weterynarz\\w*|sklep\\w* zoologiczn\\w*)"),
            UseRule.of(OfferFacts.Use.BEAUTY, "\\b(salon\\w* (kosmetyczn|fryzjersk|pieknosci|urody|beauty)\\w*|fryzjer\\w*|barber\\w*|"
                    + "gabinet\\w* kosmetyczn\\w*|manicure|paznokci)"),
            UseRule.of(OfferFacts.Use.GASTRONOMY, "\\b(lokal\\w* (\\w+ )?gastronomiczn\\w*|profil\\w* gastronomiczn\\w*|restauracj\\w*|kawiarni\\w*|"
                    + "pizzeri\\w*|bistro)"),
            UseRule.of(OfferFacts.Use.MEDICAL, "\\b(gabinet\\w* (lekarsk|stomatologiczn|medyczn|rehabilitacyjn)\\w*|przychodni\\w*)"),
            UseRule.of(OfferFacts.Use.SHOP, "\\b(sklep\\w*|butik\\w*)"),
            UseRule.of(OfferFacts.Use.OFFICE, "\\b(lokal\\w* biurow\\w*|biuro serwisowan\\w*|biura serwisowan\\w*|"
                    + "(?<!m2 nowoczesnej )(?<!m2 )powierzchni\\w* biurow\\w*(?! do wynajecia)|(?<!liczba )pomieszczen\\w* biurow\\w*|pokoj\\w* biurow\\w*|"
                    + "lokal\\w* (uslugowo|handlowo uslugowo) biurow\\w*|biur(o|a)" + OFFICE_NOT_UNIT
                    + " (o powierzchni|o pow|\\d|dla \\d|na wynajem|do wynajecia|serwisowan|2 pokojow|w budynku)|"
                    + "(wynajm\\w*|wynajecia|oferujemy|oferuje)\\W+(\\w+\\W+){0,3}biur(o|a)\\b" + OFFICE_NOT_UNIT + ")"),
            UseRule.of(OfferFacts.Use.STORAGE, "\\b(magazyn\\b|hal\\w* magazynow\\w*)"),
            UseRule.of(OfferFacts.Use.RAW, "\\b(stan\\w* deweloperski\\w*|do wykonczenia|na wykonczenie|stan\\w* surow\\w*)"));
    private static final Pattern TITLE_OFFICE = Pattern.compile("\\bbiur(o|a)\\b" + OFFICE_NOT_UNIT);
    /** A business named in the body counts when it runs or ran there: "prosperujący salon", "działał tu sklep". */
    private static final Pattern ACTIVE = Pattern.compile("(\\bpo (sklepie|salonie|gabinecie|restauracji|kawiarni)|prosperuj|dzialal|dziala\\b|"
            + "funkcjonowal|funkcjonuj|istnieje|istnial|wczesniej|dawn\\w*|obecnie|do niedawna|prowadzon|odstap|odstepne|gotowy biznes|na sprzedaz|"
            + "wyposazon|ogrodek|sala konsumpcyjn|serwowani)");
    private static final Set<OfferFacts.Use> NEEDS_ACTIVE = Set.of(OfferFacts.Use.BEAUTY, OfferFacts.Use.ANIMALS, OfferFacts.Use.SHOP,
            OfferFacts.Use.MEDICAL);
    /** The neighbourhood, not the unit: "w okolicy sklepy i restauracje". */
    private static final Pattern NEARBY = Pattern.compile("\\b(w okolicy|w sasiedztwie|w poblizu|w promieniu|blisko|obok|niedaleko|na miejscu znajdziesz|"
            + "otoczeni\\w*|wsrod|przy|pieszo)\\b");
    private static final int NEARBY_WINDOW = 60;
    private static final String CATEGORY_ATTRIBUTE = "Typ nieruchomości";
    /** The portal's own category of the unit (Gratka, Morizon). */
    private static final Map<String, OfferFacts.Use> PORTAL_USE = Map.of("biura", OfferFacts.Use.OFFICE,
            "lokale gastronomiczne", OfferFacts.Use.GASTRONOMY, "magazyny", OfferFacts.Use.STORAGE);

    private static final Pattern NOTE_TOPICS = Pattern.compile("\\b(zwierz\\w*|ps(y|ow|em|a)\\b|pies\\b|kot\\w*|grooming\\w*|weteryn\\w*|halas\\w*|"
            + "glosn\\w*|cich\\w*|bez (sprzedazy )?(gastronomii|alkoholu)|zakaz\\w*|nie zgadza|wylacznie dla|prysznic\\w*|wann\\w*|odplyw\\w*|"
            + "kratk\\w* sciekow\\w*|piwnic\\w*|wspolnot\\w*|zgod\\w* (wspolnoty|wlasciciela|zarzadcy))\\b");
    private static final int MAX_NOTE_SENTENCES = 2;
    private static final int MAX_NOTE_CHARS = 220;
    private static final String NOTE_TRIM = " -*•";
    private static final List<String> HEADER_LINES = List.of("Tytuł:", "Adres:");

    private record UseRule(OfferFacts.Use use, Pattern pattern) {

        static UseRule of(OfferFacts.Use use, String regex) {
            return new UseRule(use, Pattern.compile(regex));
        }
    }

    private UseAndNotes() {
    }

    /**
     * The portal's category, then an office in the title, then sentence by sentence (title first), skipping
     * suggestions and the neighbourhood; a salon, shop or surgery in the body only when it runs or ran there.
     */
    static Optional<OfferFacts.Use> use(String title, String text, Map<String, String> attributes) {
        Optional<OfferFacts.Use> category = Optional.ofNullable(PORTAL_USE.get(Texts.normalize(attributes.get(CATEGORY_ATTRIBUTE))));
        if (category.isPresent()) {
            return category;
        }
        String normalizedTitle = Texts.normalize(title);
        if (TITLE_OFFICE.matcher(normalizedTitle).find() && !SUGGESTION.matcher(normalizedTitle).find()) {
            return Optional.of(OfferFacts.Use.OFFICE);
        }
        return Stream.concat(Stream.of(new Sentence(normalizedTitle, true)),
                        OfferText.sentences(text).stream().map(sentence -> new Sentence(Texts.normalize(sentence), false)))
                .map(UseAndNotes::useIn)
                .flatMap(Optional::stream)
                .findFirst();
    }

    private record Sentence(String normalized, boolean title) {
    }

    private static Optional<OfferFacts.Use> useIn(Sentence sentence) {
        String text = sentence.normalized();
        for (UseRule rule : USE_RULES) {
            Matcher matcher = rule.pattern().matcher(text);
            if (!matcher.find()
                    || SUGGESTION.matcher(text.substring(0, matcher.start())).find()
                    || NEARBY.matcher(text.substring(Math.max(0, matcher.start() - NEARBY_WINDOW), matcher.start())).find()
                    || NEEDS_ACTIVE.contains(rule.use()) && !sentence.title() && !ACTIVE.matcher(text).find()) {
                continue;
            }
            return Optional.of(rule.use());
        }
        return Optional.empty();
    }

    /**
     * Up to two sentences of the ad, word for word, on animals, noise, trade restrictions, water points or a cellar.
     */
    static Optional<String> notes(String text) {
        List<String> picked = new ArrayList<>();
        for (String raw : OfferText.sentences(text)) {
            String sentence = OfferText.trim(raw, NOTE_TRIM);
            String note = sentence.length() > MAX_NOTE_CHARS ? sentence.substring(0, MAX_NOTE_CHARS) : sentence;
            if (!sentence.isEmpty() && NOTE_TOPICS.matcher(Texts.normalize(sentence)).find() && HEADER_LINES.stream().noneMatch(sentence::startsWith)
                    && !picked.contains(note)) {
                picked.add(note);
            }
            if (picked.size() == MAX_NOTE_SENTENCES) {
                break;
            }
        }
        return picked.isEmpty() ? Optional.empty() : Optional.of(String.join(" ", picked));
    }
}
