package ddns.wadosm.groomlet.enrich;

import io.micronaut.core.annotation.Nullable;
import io.micronaut.serde.annotation.Serdeable;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;

/**
 * What the language model read from an offer's text. Every field is null when the text does not say.
 *
 * @param floor          the storey the unit is on
 * @param use            what the unit is or was used for ("dawny salon fryzjerski"), not what it could be used for
 * @param useText        that use in the ad's words
 * @param streetEntrance its own entrance from the street
 * @param residential    in a residential building (neighbours above)
 * @param noSteps        step-free entrance
 * @param notes          what the ad says about animals, noise, trade restrictions, shower or floor drain
 */
@Serdeable
public record OfferFacts(@Nullable Floor floor,
                         @Nullable Use use,
                         @Nullable String useText,
                         @Nullable Boolean streetEntrance,
                         @Nullable Boolean shopWindow,
                         @Nullable Boolean water,
                         @Nullable Boolean sewage,
                         @Nullable Boolean toilet,
                         @Nullable Boolean ventilation,
                         @Nullable Boolean parking,
                         @Nullable Boolean residential,
                         @Nullable Boolean noSteps,
                         @Nullable String notes) {

    /**
     * The facts of several offers of one place: each field from the first offer that has it.
     */
    public static Optional<OfferFacts> merge(List<OfferFacts> all) {
        if (all.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new OfferFacts(
                first(all, OfferFacts::floor), first(all, OfferFacts::use), first(all, OfferFacts::useText),
                first(all, OfferFacts::streetEntrance), first(all, OfferFacts::shopWindow), first(all, OfferFacts::water),
                first(all, OfferFacts::sewage), first(all, OfferFacts::toilet), first(all, OfferFacts::ventilation),
                first(all, OfferFacts::parking), first(all, OfferFacts::residential), first(all, OfferFacts::noSteps),
                first(all, OfferFacts::notes)));
    }

    private static <T> T first(List<OfferFacts> all, Function<OfferFacts, T> field) {
        return all.stream().map(field).filter(Objects::nonNull).findFirst().orElse(null);
    }

    /**
     * @param label the value the model writes (and the app shows)
     * @param level for the "at most this floor" filter: basement -1, ground 0
     */
    public enum Floor {
        BASEMENT("suterena", -1),
        GROUND("parter", 0),
        HIGH_GROUND("wysoki parter", 0),
        FIRST("1", 1),
        SECOND("2", 2),
        THIRD("3", 3),
        FOURTH_OR_HIGHER("4+", 4),
        SEVERAL("kilka", 0);

        private final String label;
        private final int level;

        Floor(String label, int level) {
            this.label = label;
            this.level = level;
        }

        public String label() {
            return label;
        }

        public int level() {
            return level;
        }

        static Optional<Floor> byLabel(String label) {
            return Arrays.stream(values()).filter(floor -> floor.label.equals(label)).findFirst();
        }
    }

    public enum Use {
        BEAUTY("fryzjer/kosmetyka"),
        ANIMALS("zwierzęta"),
        MEDICAL("medyczny"),
        SHOP("sklep"),
        GASTRONOMY("gastronomia"),
        OFFICE("biuro"),
        SERVICES("usługi"),
        STORAGE("magazyn"),
        RAW("surowy"),
        OTHER("inny");

        private final String label;

        Use(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }

        static Optional<Use> byLabel(String label) {
            return Arrays.stream(values()).filter(use -> use.label.equals(label)).findFirst();
        }
    }
}
