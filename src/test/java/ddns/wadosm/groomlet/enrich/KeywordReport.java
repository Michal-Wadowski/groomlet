package ddns.wadosm.groomlet.enrich;

import ddns.wadosm.groomlet.offer.Offer;
import ddns.wadosm.groomlet.source.Listing;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Keyword analyzer, a developer tool for writing and checking the fact rules on real ads (not a test).
 * <ul>
 *     <li>{@code words <file> <lemma>...}: for each base form (any inflection), in how many offers it appears and its
 *     most frequent contexts (base forms of 3 words on each side), to find phrasings the rules miss.</li>
 *     <li>{@code facts <file>}: for each fact, how many offers got each value, with sample evidence.</li>
 *     <li>{@code offers <file>}: every offer's facts with their evidence, to label offers for the tests.</li>
 * </ul>
 * The file is a JSON-lines export of the offers collection ({@code {"_id": ..., "listing": {...}}} per line), e.g.
 * {@code mongoexport -d groomlet -c offers --jsonFormat=relaxed}. Run with the test classpath (README, "Facts read from the
 * descriptions").
 */
@Slf4j
final class KeywordReport {

    private static final int CONTEXT = 3;
    private static final int TOP_CONTEXTS = 40;
    private static final int SAMPLES = 15;

    private KeywordReport() {
    }

    public static void main(String[] args) throws IOException {
        Map<String, String> inputs = inputs(Path.of(args[1]));
        switch (args[0]) {
            case "words" -> Arrays.stream(args, 2, args.length).forEach(lemma -> words(inputs, lemma));
            case "facts" -> facts(inputs);
            case "offers" -> inputs.forEach((id, input) -> log.info("{} {}", id, GroomingFacts.of(input)));
            default -> throw new IllegalArgumentException("words or facts");
        }
    }

    /** Offer id to the text the rules read (boilerplate across all offers removed). */
    private static Map<String, String> inputs(Path file) throws IOException {
        JsonMapper json = JsonMapper.builder().build();
        Map<String, Listing> listings = new LinkedHashMap<>();
        for (String line : Files.readAllLines(file)) {
            if (!line.isBlank()) {
                JsonNode node = json.readTree(line);
                listings.put(node.path("_id").asString(), ListingJson.of(node.path("listing")));
            }
        }
        List<Offer> offers = listings.entrySet().stream()
                .map(entry -> Offer.builder().id(entry.getKey()).listing(entry.getValue()).build()).toList();
        Set<String> boilerplate = OfferText.boilerplate(offers);
        FactsExtractor extractor = new FactsExtractor();
        Map<String, String> inputs = new LinkedHashMap<>();
        listings.forEach((id, listing) -> inputs.put(id, extractor.input(listing, boilerplate)));
        return inputs;
    }

    private static void words(Map<String, String> inputs, String lemma) {
        Map<String, Integer> contexts = new HashMap<>();
        int offers = 0;
        for (String input : inputs.values()) {
            List<PolishWords.Word> words = PolishWords.of(input);
            boolean found = false;
            for (int i = 0; i < words.size(); i++) {
                if (words.get(i).is(lemma)) {
                    found = true;
                    contexts.merge(context(words, i), 1, Integer::sum);
                }
            }
            offers += found ? 1 : 0;
        }
        log.info("== {}: {} offers", lemma, offers);
        contexts.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed()).limit(TOP_CONTEXTS)
                .forEach(entry -> log.info("{} x {}", String.format("%4d", entry.getValue()), entry.getKey()));
    }

    private static String context(List<PolishWords.Word> words, int at) {
        return words.subList(Math.max(0, at - CONTEXT), Math.min(words.size(), at + CONTEXT + 1)).stream()
                .map(word -> word.lemmas().iterator().next()).collect(Collectors.joining(" "));
    }

    private static void facts(Map<String, String> inputs) {
        Map<String, Map<String, List<String>>> byFact = new LinkedHashMap<>();
        inputs.forEach((id, input) -> GroomingFacts.of(input).forEach((fact, found) -> found.forEach(value ->
                byFact.computeIfAbsent(fact, key -> new LinkedHashMap<>()).computeIfAbsent(value.value(), key -> new ArrayList<>())
                        .add(id + ": " + value.evidence()))));
        byFact.forEach((fact, values) -> {
            log.info("== {}", fact);
            values.entrySet().stream().sorted(Comparator.comparing((Map.Entry<String, List<String>> entry) -> entry.getValue().size()).reversed())
                    .forEach(entry -> {
                        log.info("  {}: {} offers", entry.getKey(), entry.getValue().size());
                        entry.getValue().stream().limit(SAMPLES).forEach(sample -> log.info("      {}", sample));
                    });
        });
        log.info("offers: {}", inputs.size());
    }

}
