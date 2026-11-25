package ddns.wadosm.groomlet.enrich;

import io.micronaut.core.annotation.Nullable;

/**
 * How well a place suits a dog or cat grooming salon, from its facts: running water above all, a tiled floor and a
 * place to bathe animals, grooming or hairdressing there before; a pure office, no water or animals banned count
 * against. Only for sorting and a badge, never to hide a place.
 */
public final class GroomingFit {

    private static final int WATER = 3;
    private static final int NO_WATER = -5;
    private static final int TOILET = 1;
    private static final int BATH_POINT = 2;
    private static final int TILES = 2;
    private static final int PAST_ANIMALS = 3;
    private static final int PAST_BEAUTY = 2;
    private static final int GROOMING_NAMED = 2;
    private static final int ANIMALS_ALLOWED = 1;
    private static final int ANIMALS_BANNED = -3;
    private static final int OFFICE = -2;
    private static final int ABOVE_FIRST_FLOOR = -1;
    private static final int FIRST_FLOOR_LEVEL = 1;

    private GroomingFit() {
    }

    public static int score(@Nullable OfferFacts facts) {
        if (facts == null) {
            return 0;
        }
        int score = 0;
        score += Boolean.TRUE.equals(facts.water()) ? WATER : Boolean.FALSE.equals(facts.water()) ? NO_WATER : 0;
        score += Boolean.TRUE.equals(facts.toilet()) ? TOILET : 0;
        score += Boolean.TRUE.equals(facts.bathPoint()) ? BATH_POINT : 0;
        score += facts.floorings().contains(OfferFacts.Flooring.TILES) ? TILES : 0;
        score += facts.use() == OfferFacts.Use.ANIMALS ? PAST_ANIMALS : 0;
        score += facts.use() == OfferFacts.Use.BEAUTY ? PAST_BEAUTY : 0;
        score += facts.use() == OfferFacts.Use.OFFICE ? OFFICE : 0;
        score += Boolean.TRUE.equals(facts.grooming()) ? GROOMING_NAMED : 0;
        score += facts.animals() == OfferFacts.Animals.ALLOWED ? ANIMALS_ALLOWED : facts.animals() == OfferFacts.Animals.BANNED ? ANIMALS_BANNED : 0;
        score += facts.floor() != null && facts.floor().level() > FIRST_FLOOR_LEVEL ? ABOVE_FIRST_FLOOR : 0;
        return score;
    }
}
