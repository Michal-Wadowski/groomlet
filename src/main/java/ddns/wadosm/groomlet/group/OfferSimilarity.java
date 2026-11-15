package ddns.wadosm.groomlet.group;

import ddns.wadosm.groomlet.image.DifferenceHash;
import ddns.wadosm.groomlet.offer.Offer;
import ddns.wadosm.groomlet.parse.Texts;
import ddns.wadosm.groomlet.source.Geo;
import ddns.wadosm.groomlet.source.Listing;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Decides whether two offers show the same place. No language model: the same place on two portals is nearly always
 * the same agent's text and photos, so cheap exact signals beat semantic similarity, which would also merge two
 * different units described with the same agency template.
 * <ul>
 *     <li>veto: clearly different area, or precise positions far apart;</li>
 *     <li>duplicate: shared description (word 4-gram overlap), a shared photo (fingerprint), or the same area and
 *     price at the same position or street.</li>
 * </ul>
 */
public final class OfferSimilarity {

    static final double AREA_SAME_RATIO = 0.03;
    static final double AREA_SAME_MIN_M2 = 1.0;
    static final double AREA_DIFFERENT_RATIO = 0.08;
    static final double AREA_DIFFERENT_MIN_M2 = 2.0;
    static final double PRICE_SAME_RATIO = 0.05;
    static final double NEAR_METERS = 150;
    static final double FAR_METERS = 800;
    static final double TEXT_OVERLAP = 0.5;
    static final int MIN_SHINGLES = 12;
    static final int SHINGLE_WORDS = 4;
    static final int SAME_PHOTO_BITS = 6;
    static final int MIN_STREET_WORD = 5;
    private static final int PERCENT = 100;
    private static final int SCORE_PER_PHOTO = 50;
    private static final int SCORE_SAME_PLACE = 40;
    private static final Set<String> NOT_STREETS = Set.of("warszawa", "mokotow", "mazowieckie", "lokal", "uzytkowy", "wynajem",
            "sluzew", "ksawerow", "stary", "dolny", "gorny", "aleja", "ulica", "osiedle");

    private OfferSimilarity() {
    }

    public record Match(boolean duplicate, int score, String reason) {

        static final Match NONE = new Match(false, 0, "");
    }

    public static Match compare(Offer first, Offer second) {
        Listing a = first.listing();
        Listing b = second.listing();
        if (different(a.area(), b.area(), AREA_DIFFERENT_RATIO, AREA_DIFFERENT_MIN_M2)) {
            return Match.NONE;
        }
        Double distance = distance(a.geo(), b.geo());
        if (distance != null && distance > FAR_METERS) {
            return Match.NONE;
        }
        boolean sameArea = !different(a.area(), b.area(), AREA_SAME_RATIO, AREA_SAME_MIN_M2) && a.area() != null && b.area() != null;
        boolean samePrice = a.price() != null && b.price() != null
                && Math.abs(a.price() - b.price()) <= PRICE_SAME_RATIO * Math.max(a.price(), b.price());
        // One portal listing the same place twice is rare; an agency listing several units of one building with one
        // text is common, so there the figures must match too
        if (a.source().equals(b.source()) && !(sameArea && samePrice)) {
            return Match.NONE;
        }
        double overlap = textOverlap(a, b);
        if (overlap >= TEXT_OVERLAP) {
            int percent = (int) Math.round(overlap * PERCENT);
            return new Match(true, percent, "wspólny opis (%d%%)".formatted(percent));
        }
        long photos = sharedPhotos(first.hashes(), second.hashes());
        if (photos > 0) {
            return new Match(true, (int) (photos * SCORE_PER_PHOTO), "wspólne zdjęcia (%d)".formatted(photos));
        }
        boolean samePlace = distance != null && distance <= NEAR_METERS || sameStreet(a.address(), b.address());
        if (sameArea && samePrice && samePlace) {
            return new Match(true, SCORE_SAME_PLACE, "ten sam metraż, cena i miejsce");
        }
        return Match.NONE;
    }

    private static boolean different(Double first, Double second, double ratio, double minimum) {
        if (first == null || second == null) {
            return false;
        }
        return Math.abs(first - second) > Math.max(minimum, ratio * Math.max(first, second));
    }

    private static Double distance(Geo first, Geo second) {
        return first != null && second != null && first.precise() && second.precise() ? first.metersTo(second) : null;
    }

    static double textOverlap(Listing first, Listing second) {
        Set<Integer> a = shingles(first.description());
        Set<Integer> b = shingles(second.description());
        if (a.size() < MIN_SHINGLES || b.size() < MIN_SHINGLES) {
            return 0;
        }
        Set<Integer> common = new HashSet<>(a);
        common.retainAll(b);
        return (double) common.size() / Math.min(a.size(), b.size());
    }

    static Set<Integer> shingles(String text) {
        String[] words = Texts.normalize(text).split(" ");
        Set<Integer> shingles = new HashSet<>();
        for (int i = 0; i + SHINGLE_WORDS <= words.length; i++) {
            shingles.add(String.join(" ", Arrays.copyOfRange(words, i, i + SHINGLE_WORDS)).hashCode());
        }
        return shingles;
    }

    private static long sharedPhotos(List<Long> first, List<Long> second) {
        return first.stream().filter(hash -> second.stream().anyMatch(other -> DifferenceHash.distance(hash, other) <= SAME_PHOTO_BITS)).count();
    }

    static boolean sameStreet(String first, String second) {
        Set<String> a = streetWords(first);
        Set<String> b = streetWords(second);
        return a.stream().anyMatch(b::contains);
    }

    private static Set<String> streetWords(String address) {
        return Arrays.stream(Texts.normalize(address).split(" "))
                .filter(word -> word.length() >= MIN_STREET_WORD && !NOT_STREETS.contains(word))
                .collect(Collectors.toSet());
    }
}
