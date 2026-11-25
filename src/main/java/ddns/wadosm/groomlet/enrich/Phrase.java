package ddns.wadosm.groomlet.enrich;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

/**
 * A phrase over {@link PolishWords} base forms, so one rule covers every inflection: {@code "ciepły woda"} finds
 * "ciepłej wody", "ciepła woda" and "ciepłą wodą". Written with normalized words separated by spaces:
 * <ul>
 *     <li>{@code a|b} — either base form;</li>
 *     <li>{@code grooming*} — any word whose written form or base form starts with it;</li>
 *     <li>{@code ~2} — up to two other words in between.</li>
 * </ul>
 */
record Phrase(String source, List<Step> steps) {

    /** Words before a phrase that negate it: "brak klimatyzacji", "bez wody", "nie ma toalety". */
    private static final Set<String> NEGATIONS = Set.of("brak", "bez");
    /** "Nie ma", "nie posiada", "nie jest", "nie nadaje się", "nie akceptujemy", "nie wyraża zgody". */
    private static final Set<String> NEGATED_VERBS = Set.of("miec", "posiadac", "byc", "nadawac", "akceptowac", "zgadzac", "wyrazac",
            "dopuszczac", "przewidywac");
    /** After the word: "Prysznica brak", "Klimatyzacji nie ma", "Klimatyzacja niedostępna", "Woda: brak". */
    private static final Set<String> NEGATIONS_AFTER = Set.of("brak", "nie", "niedostepny", "niedozwolony", "zabroniony", "wykluczony",
            "niemozliwy");
    private static final String NOT = "nie";
    private static final String YES = "tak";
    private static final int NEGATION_WINDOW = 3;
    /** "Nie nadaje się na salon groomerski": the negated verb may be further from the word than "brak". */
    private static final int NEGATED_VERB_WINDOW = 5;
    private static final String GAP = "~";
    private static final String PREFIX = "*";
    private static final String ALTERNATIVE = "\\|";

    /**
     * @param alternatives base forms (or prefixes ending with *), any of which matches
     * @param gapBefore    other words allowed before this one
     */
    record Step(List<String> alternatives, int gapBefore) {

        boolean matches(PolishWords.Word word) {
            return alternatives.stream().anyMatch(alternative -> alternative.endsWith(PREFIX)
                    ? startsWith(word, alternative.substring(0, alternative.length() - PREFIX.length()))
                    : word.is(alternative));
        }

        private static boolean startsWith(PolishWords.Word word, String start) {
            return word.text().startsWith(start) || word.lemmas().stream().anyMatch(lemma -> lemma.startsWith(start));
        }
    }

    /** Where a phrase was found: words {@code start} (inclusive) to {@code end} (exclusive). */
    record Match(int start, int end) {
    }

    static Phrase of(String source) {
        List<Step> steps = new ArrayList<>();
        int gap = 0;
        for (String token : source.trim().split("\\s+")) {
            if (token.startsWith(GAP)) {
                gap = Integer.parseInt(token.substring(GAP.length()));
            } else {
                steps.add(new Step(Arrays.asList(token.split(ALTERNATIVE)), gap));
                gap = 0;
            }
        }
        return new Phrase(source, List.copyOf(steps));
    }

    List<Match> find(List<PolishWords.Word> words) {
        List<Match> matches = new ArrayList<>();
        for (int start = 0; start < words.size(); start++) {
            int end = matchFrom(words, start);
            if (end > 0) {
                matches.add(new Match(start, end));
            }
        }
        return matches;
    }

    /** The end of the phrase starting at this word, or 0. */
    private int matchFrom(List<PolishWords.Word> words, int start) {
        if (!steps.getFirst().matches(words.get(start))) {
            return 0;
        }
        int at = start + 1;
        for (Step step : steps.subList(1, steps.size())) {
            int found = -1;
            for (int candidate = at; candidate <= Math.min(words.size() - 1, at + step.gapBefore()); candidate++) {
                if (step.matches(words.get(candidate))) {
                    found = candidate;
                    break;
                }
            }
            if (found < 0) {
                return 0;
            }
            at = found + 1;
        }
        return at;
    }

    /** "Brak X", "bez X", "nie ma X" before it, or "X: nie" (a portal's parameter list) right after it. */
    static boolean negated(List<PolishWords.Word> words, Match match) {
        // "Dostępne w budynku: brak; klimatyzacja: tak" — a portal's "tak" right after wins over a "brak" before
        boolean saidYes = match.end() < words.size() && words.get(match.end()).is(YES);
        for (int i = Math.max(0, match.start() - NEGATED_VERB_WINDOW); i < match.start() && !saidYes; i++) {
            PolishWords.Word word = words.get(i);
            boolean near = i >= match.start() - NEGATION_WINDOW;
            if (near && NEGATIONS.stream().anyMatch(word::is)
                    || word.is(NOT) && i + 1 < match.start() && NEGATED_VERBS.stream().anyMatch(words.get(i + 1)::is)) {
                return true;
            }
        }
        return match.end() < words.size() && NEGATIONS_AFTER.stream().anyMatch(words.get(match.end())::is);
    }
}
