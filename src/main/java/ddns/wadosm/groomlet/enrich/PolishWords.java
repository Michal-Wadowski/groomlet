package ddns.wadosm.groomlet.enrich;

import ddns.wadosm.groomlet.parse.Texts;
import morfologik.stemming.WordData;
import morfologik.stemming.polish.PolishStemmer;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Words of a Polish text with their base forms (lemmas) from the PoliMorf dictionary (Morfologik): "psów", "psem" and
 * "psa" are all "pies", "wodą" is "woda", "dwóch" is "dwa", "drugim" is "drugi". Lemmas are kept {@link Texts#normalize
 * normalized} (no diacritics), so rules can be written plainly. A word the dictionary lacks (an ad typed without Polish
 * letters, a loanword like "groomingu") keeps its normalized form, plus a stem for the loanwords that matter here.
 */
final class PolishWords {

    /** Letters and digits, Polish letters included; everything else separates words. */
    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}]+");
    /** Loanwords missing from the dictionary, by the start of their normalized form. */
    private static final Map<String, String> LOANWORD_STEMS = Map.of("groom", "grooming", "barber", "barber", "spa", "spa");
    private static final ThreadLocal<PolishStemmer> STEMMER = ThreadLocal.withInitial(PolishStemmer::new);

    /**
     * @param text   the word as written, normalized
     * @param lemmas its base forms, normalized; at least the word itself when the dictionary lacks it
     */
    record Word(String text, Set<String> lemmas) {

        boolean is(String lemma) {
            return lemmas.contains(lemma);
        }
    }

    private PolishWords() {
    }

    static List<Word> of(String text) {
        List<Word> words = new ArrayList<>();
        Matcher matcher = WORD.matcher(text == null ? "" : text);
        while (matcher.find()) {
            String written = matcher.group().toLowerCase(Locale.ROOT);
            String normalized = Texts.normalize(written);
            if (!normalized.isEmpty()) {
                words.add(new Word(normalized, lemmas(written, normalized)));
            }
        }
        return words;
    }

    private static Set<String> lemmas(String written, String normalized) {
        Set<String> lemmas = new LinkedHashSet<>();
        for (WordData data : STEMMER.get().lookup(written)) {
            lemmas.add(Texts.normalize(data.getStem().toString()));
        }
        if (lemmas.isEmpty()) {
            lemmas.add(normalized);
            LOANWORD_STEMS.forEach((start, stem) -> {
                if (normalized.startsWith(start)) {
                    lemmas.add(stem);
                }
            });
        }
        return lemmas;
    }
}
