package ddns.wadosm.groomlet.location;

import ddns.wadosm.groomlet.parse.Texts;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The forms in which a Polish place name appears in a text, in {@link Texts#normalize} form. Ads inflect names: "na
 * Mokotowie", "przy Puławskiej", "w Ursynowie". Rather than a dictionary, every word gets its stem (the word without a
 * final vowel) followed by the usual case endings. That over-generates harmlessly ("mokotowami") and never produces
 * the adjective of a name ("Mokotowska" is a street in Śródmieście, not Mokotów).
 */
final class NameForms {

    private static final List<String> ENDINGS = List.of("a", "e", "i", "y", "u", "o", "ie", "em", "owi", "ach", "ami", "ym", "ej", "iej",
            "ego", "im", "ich", "ow");
    private static final Pattern FINAL_VOWEL = Pattern.compile("[aeiouy]$");
    /** A word this short (or a number, "II") is kept as written: its stem would match unrelated words. */
    private static final int MIN_INFLECTED_LENGTH = 4;
    private static final int MAX_FORMS = 400;

    private NameForms() {
    }

    /**
     * @param name a name as written ("Stary Mokotów", "Puławska")
     * @return word sequences, the name as written first
     */
    static List<List<String>> of(String name) {
        List<String> words = List.of(Texts.normalize(name).split(" "));
        if (words.isEmpty() || words.getFirst().isEmpty()) {
            return List.of();
        }
        List<List<String>> forms = new ArrayList<>();
        forms.add(List.of());
        for (String word : words) {
            List<List<String>> extended = new ArrayList<>();
            for (List<String> prefix : forms) {
                for (String form : wordForms(word)) {
                    if (extended.size() < MAX_FORMS) {
                        List<String> next = new ArrayList<>(prefix);
                        next.add(form);
                        extended.add(List.copyOf(next));
                    }
                }
            }
            forms = extended;
        }
        return forms;
    }

    static Set<String> wordForms(String word) {
        Set<String> forms = new LinkedHashSet<>();
        forms.add(word);
        if (word.length() < MIN_INFLECTED_LENGTH || !word.chars().allMatch(Character::isLetter)) {
            return forms;
        }
        String stem = FINAL_VOWEL.matcher(word).replaceAll("");
        ENDINGS.forEach(ending -> forms.add(stem + ending));
        return forms;
    }
}
