package ddns.wadosm.groomlet.source.adapters;

import ddns.wadosm.groomlet.GroomletProperties;
import io.micronaut.context.annotation.Factory;
import jakarta.inject.Named;
import jakarta.inject.Singleton;

@Factory
class NuxtPortals {

    static final String GRATKA = "gratka";
    static final String MORIZON = "morizon";

    @Singleton
    @Named(GRATKA)
    NuxtPortalAdapter gratka(GroomletProperties properties) {
        return new NuxtPortalAdapter(GRATKA, "Gratka", "https://gratka.pl",
                "https://gratka.pl/nieruchomosci/lokale-uzytkowe/warszawa/mokotow/wynajem"
                        + "?powierzchnia-w-m2:min=%d&powierzchnia-w-m2:max=%d&sort=newest",
                properties.areaMin(), properties.areaMax());
    }

    @Singleton
    @Named(MORIZON)
    NuxtPortalAdapter morizon(GroomletProperties properties) {
        return new NuxtPortalAdapter(MORIZON, "Morizon", "https://www.morizon.pl",
                "https://www.morizon.pl/do-wynajecia/komercyjne/lokale-uzytkowe/warszawa/mokotow/"
                        // A sort parameter makes morizon redirect to a URL with raw brackets, which is not a valid URI
                        + "?ps%%5Bliving_area_from%%5D=%d&ps%%5Bliving_area_to%%5D=%d",
                properties.areaMin(), properties.areaMax());
    }
}
