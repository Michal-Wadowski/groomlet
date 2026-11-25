package ddns.wadosm.groomlet.enrich;

import ddns.wadosm.groomlet.offer.Offer;
import ddns.wadosm.groomlet.parse.Texts;
import ddns.wadosm.groomlet.source.Listing;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * The text the facts are read from: title, address, the portal's parameters, the description without agency
 * boilerplate, phone numbers and links, then the "key: value" lines and bullets of the offer page that the description
 * lacks (Otodom's "Piętro: parter", "Media: woda").
 */
final class OfferText {

    /** Also "szczegóły.Pomimo": portals that glue sentences without a space. */
    private static final Pattern SENTENCES = Pattern.compile("(?<=[.!?])\\s+|(?<=[a-ząćęłńóśźż][.!?])(?=[A-ZĄĆĘŁŃÓŚŹŻ])|\\n+",
            Pattern.UNICODE_CHARACTER_CLASS);
    private static final int MIN_BOILERPLATE_WORDS = 8;
    /** Places (groups), not offers: one place on five portals repeats its own text five times. */
    private static final int MIN_BOILERPLATE_PLACES = 3;
    /** A sentence with one of these may be a fact repeated across the units of one building: never boilerplate. */
    private static final Pattern FACT_WORDS = Pattern.compile("\\b(witryn|wod[aeyz]?\\b|umywal|kanaliz|odplyw|wc\\b|toalet|lazien|klimaty|wentyl|"
            + "parking|postoj|pietr|parter|suteren|wejsc|schod|blok|kamienic|mieszkal|zwierz|psy\\b|psow|prysznic|ogrzew|grzew|bojler|"
            + "plytk|gres|terakot|wykladzin|parkiet|panel|klimaty|groom)");
    private static final List<Pattern> NEVER_FACTS = Arrays.stream(new String[]{
                    "(\\+48[\\s-]?)?\\d{3}[\\s-]?\\d{3}[\\s-]?\\d{3}", "\\S+@\\S+\\.\\S+", "https?://\\S+|www\\.\\S+", "poka[zż] telefon", "\\{#\\w+\\}"})
            .map(pattern -> Pattern.compile(pattern, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE))
            .toList();
    private static final Pattern NOISE_LINES = Pattern.compile("(#+ |::|numer (oferty|ogłoszenia)|nr licencji|data (dodania|publikacji)|aktualizacja|"
            + "liczba odsłon|statystyki|zobacz na mapie|sprawdź|plany miejscowe|finansowanie|informacje o ogłoszeniodawcy|"
            + "lokalizacja i najbliższa okolica|ogłoszenie biura|oferta (dodana|od)|tel\\.?:|telefon|poniedziałek|sobota|czynsz|kaucja|cena|"
            + "powierzchnia|pow\\.|rok budowy|liczba pokoi)", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Set<String> NOISY_ATTRIBUTES = Set.of("Data dodania", "Aktualizacja", "Liczba odsłon", "Numer ogłoszenia", "price",
            "price_per_m", "m", "lokalizacja", "Cena", "Podbicie", "Rynek", "Pow. całkowita", "Powierzchnia", "Dostępne od", "free_from",
            "Cena do negocjacji", "Rodzaj umowy", "Forma własności", "Depozyt za wynajem", "Pow. użytkowa");
    private static final String LINE_TRIM = " -–*";
    private static final String EXTRA_TRIM = " |*:";
    private static final int MIN_LINE = 4;
    /** A longer line that starts like noise ("Czynsz 4200 zł, parking w cenie, ogrzewanie gazowe") also says facts. */
    private static final int MAX_NOISE_LINE = 80;
    private static final int MIN_BULLET_WORDS = 2;
    private static final List<String> BULLETS = List.of("* ", "- ");

    private OfferText() {
    }

    static List<String> sentences(String text) {
        return Arrays.stream(SENTENCES.split(Optional.ofNullable(text).orElse(""))).filter(sentence -> !sentence.isBlank()).toList();
    }

    /**
     * Normalized sentences of at least {@value #MIN_BOILERPLATE_WORDS} words that appear in the descriptions of at
     * least {@value #MIN_BOILERPLATE_PLACES} places: an agency's or a building manager's standard text.
     */
    static Set<String> boilerplate(Collection<Offer> offers) {
        Map<String, Set<String>> places = new HashMap<>();
        offers.forEach(offer -> sentences(offer.listing().description()).stream()
                .map(Texts::normalize)
                .filter(sentence -> sentence.split(" ").length >= MIN_BOILERPLATE_WORDS && !FACT_WORDS.matcher(sentence).find())
                .forEach(sentence -> places.computeIfAbsent(sentence, key -> new HashSet<>())
                        .add(Optional.ofNullable(offer.groupId()).orElse(offer.id()))));
        return places.entrySet().stream().filter(entry -> entry.getValue().size() >= MIN_BOILERPLATE_PLACES).map(Map.Entry::getKey)
                .collect(Collectors.toUnmodifiableSet());
    }

    static String of(Listing listing, Set<String> boilerplate) {
        Map<String, String> attributes = new LinkedHashMap<>();
        Optional.ofNullable(listing.attributes()).orElse(Map.of()).forEach((name, value) -> {
            if (!NOISY_ATTRIBUTES.contains(name) && !Texts.isBlank(value)) {
                attributes.put(name, value);
            }
        });
        String description = description(listing.description(), boilerplate);
        List<String> parts = new ArrayList<>();
        Optional.ofNullable(listing.title()).filter(title -> !title.isBlank()).ifPresent(title -> parts.add("Tytuł: " + title.strip()));
        Optional.ofNullable(listing.address()).filter(address -> !address.isBlank()).ifPresent(address -> parts.add("Adres: " + address.strip()));
        if (!attributes.isEmpty()) {
            parts.add("\nParametry:\n" + attributes.entrySet().stream().map(entry -> "- " + entry.getKey() + ": " + entry.getValue())
                    .collect(Collectors.joining("\n")));
        }
        if (!description.isEmpty()) {
            parts.add("\nOpis:\n" + description);
        }
        List<String> extras = pageExtras(listing.pageText(), Texts.normalize(description + " " + attributes));
        if (!extras.isEmpty()) {
            parts.add("\nZe strony ogłoszenia:\n" + extras.stream().map(extra -> "- " + extra).collect(Collectors.joining("\n")));
        }
        return String.join("\n", parts).strip();
    }

    private static String description(String text, Set<String> boilerplate) {
        return Optional.ofNullable(text).orElse("").lines()
                .map(paragraph -> sentences(paragraph).stream().filter(sentence -> !boilerplate.contains(Texts.normalize(sentence)))
                        .collect(Collectors.joining(" ")))
                .map(line -> trim(withoutNeverFacts(line), LINE_TRIM))
                .filter(line -> !line.isEmpty() && (line.length() > MAX_NOISE_LINE || !NOISE_LINES.matcher(line).lookingAt()))
                .collect(Collectors.joining("\n"));
    }

    /**
     * Lines of the page text that the description and parameters lack: only "key: value" lines and bullet items.
     */
    private static List<String> pageExtras(String pageText, String known) {
        List<String> extras = new ArrayList<>();
        Optional.ofNullable(pageText).orElse("").lines().map(String::strip).forEach(line -> {
            boolean bullet = BULLETS.stream().anyMatch(line::startsWith);
            String body = bullet ? line.substring(BULLETS.getFirst().length()).strip() : line;
            if (NOISE_LINES.matcher(body).lookingAt() || body.length() < MIN_LINE || !(bullet || body.contains(":"))) {
                return;
            }
            String cleaned = trim(withoutNeverFacts(body), EXTRA_TRIM).replace("**", "");
            String normalized = Texts.normalize(cleaned);
            boolean news = !normalized.isEmpty() && !known.contains(normalized) && !extras.contains(cleaned);
            boolean keyValue = cleaned.length() >= MIN_LINE && cleaned.contains(":");
            boolean item = bullet && cleaned.split("\\s+").length >= MIN_BULLET_WORDS;
            if (news && (keyValue || item)) {
                extras.add(cleaned);
            }
        });
        return extras;
    }

    private static String withoutNeverFacts(String line) {
        String result = line;
        for (Pattern pattern : NEVER_FACTS) {
            result = pattern.matcher(result).replaceAll("");
        }
        return result;
    }

    /** The text without any of these characters at either end. */
    static String trim(String text, String characters) {
        int start = 0;
        int end = text.length();
        while (start < end && characters.indexOf(text.charAt(start)) >= 0) {
            start++;
        }
        while (end > start && characters.indexOf(text.charAt(end - 1)) >= 0) {
            end--;
        }
        return text.substring(start, end);
    }
}
