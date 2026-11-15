package ddns.wadosm.groomlet.zone;

import ddns.wadosm.groomlet.Fixtures;
import ddns.wadosm.groomlet.source.Geo;
import ddns.wadosm.groomlet.source.Listing;
import ddns.wadosm.groomlet.source.OfferKind;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SearchZoneTest {

    private final SearchZone zone = Fixtures.zone();

    private static Listing listing(String title, String address, String description, Geo geo) {
        return Listing.builder().source("test").externalId("1").url("u").title(title).address(address).description(description)
                .geo(geo).kind(OfferKind.OFFER).active(true).build();
    }

    @Test
    void precisePositionDecides() {
        Geo walbrzyska = new Geo(52.17403707, 21.02079025, true);
        Geo metroWilanowska = new Geo(52.1806, 21.0233, true);
        Geo bobrowiecka = new Geo(52.198785, 21.046405, true);
        Geo bokserska = new Geo(52.17133, 20.988985, true);

        assertThat(zone.evaluate(listing("Lokal", "Puławska", null, walbrzyska)).reason()).isEqualTo("pozycja: Służew");
        assertThat(zone.evaluate(listing("Lokal", "x", null, metroWilanowska)).reason()).isEqualTo("pozycja: Ksawerów");
        assertThat(zone.evaluate(listing("Lokal przy Wilanowskiej", "Służew", null, bokserska)).inZone()).isFalse();
        assertThat(zone.evaluate(listing("Lokal przy metrze Służew", "Bobrowiecka", null, bobrowiecka))).satisfies(match -> {
            assertThat(match.inZone()).isFalse();
            assertThat(match.reason()).contains("poza strefą");
        });
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Lokal 40 m²|Mokotów, Ksawerów|Opis|true",
            "Lokal na Służewie|Mokotów||true",
            "Lokal|Mokotów|Dwa kroki od metra Wilanowska.|true",
            "Lokal|ul. Puławska 145, Mokotów||true",
            "Lokal|Mokotów|Blisko ulicy Puławskiej.|false",
            "Biuro na Służewcu|Postępu, Mokotów||false",
            "Biuro|Domaniewska|Służewiec Przemysłowy|false",
            "Lokal użytkowy Warszawa Mokotów, Marynarska|Warszawa (Mokotów)|Blisko metra Wilanowska.|false",
            "Lokal|Domaniewska, Ksawerów||true"})
    void withoutPreciseTextDecides(String title, String address, String description, boolean inZone) {
        Geo districtCentre = new Geo(52.19, 21.03, false);

        assertThat(zone.evaluate(listing(title, address, description, districtCentre)).inZone()).isEqualTo(inZone);
    }
}
