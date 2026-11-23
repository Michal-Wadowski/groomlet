package ddns.wadosm.groomlet.location;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Finds names (word sequences in {@link ddns.wadosm.groomlet.parse.Texts#normalize} form) in a text split into words.
 * Indexed by the first word, so a text is scanned once whatever the number of names (thousands of streets).
 *
 * @param <T> what a name stands for
 */
final class NameIndex<T> {

    private final Map<String, List<Entry<T>>> byFirstWord = new HashMap<>();

    void add(List<String> words, T value) {
        if (!words.isEmpty()) {
            byFirstWord.computeIfAbsent(words.getFirst(), key -> new ArrayList<>()).add(new Entry<>(words, value));
        }
    }

    void addAllForms(String name, T value) {
        NameForms.of(name).forEach(words -> add(words, value));
    }

    /**
     * Every occurrence, the longest name at a position only ("Stary Mokotów" rather than "Mokotów" inside it).
     */
    List<Match<T>> find(List<String> words) {
        List<Match<T>> matches = new ArrayList<>();
        int position = 0;
        while (position < words.size()) {
            Match<T> longest = null;
            for (Entry<T> entry : byFirstWord.getOrDefault(words.get(position), List.of())) {
                if (startsAt(words, position, entry.words()) && (longest == null || entry.words().size() > longest.length())) {
                    longest = new Match<>(entry.value(), position, entry.words().size());
                }
            }
            if (longest != null) {
                Match<T> found = longest;
                // Other values with the same name at the same place (a street name in several districts)
                byFirstWord.get(words.get(position)).stream()
                        .filter(entry -> entry.words().size() == found.length() && startsAt(words, found.start(), entry.words()))
                        .forEach(entry -> matches.add(new Match<>(entry.value(), found.start(), found.length())));
                position += found.length();
            } else {
                position++;
            }
        }
        return matches.stream().distinct().toList();
    }

    private static boolean startsAt(List<String> words, int position, List<String> name) {
        if (position + name.size() > words.size()) {
            return false;
        }
        for (int i = 0; i < name.size(); i++) {
            if (!words.get(position + i).equals(name.get(i))) {
                return false;
            }
        }
        return true;
    }

    record Match<T>(T value, int start, int length) {

        int end() {
            return start + length;
        }
    }

    private record Entry<T>(List<String> words, T value) {
    }
}
