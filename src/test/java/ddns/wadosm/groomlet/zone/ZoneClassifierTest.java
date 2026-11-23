package ddns.wadosm.groomlet.zone;

import ddns.wadosm.groomlet.Fixtures;
import ddns.wadosm.groomlet.source.Geo;
import ddns.wadosm.groomlet.source.Listing;
import ddns.wadosm.groomlet.source.OfferKind;
import ddns.wadosm.groomlet.source.SearchScope;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ZoneClassifierTest {

    private final ZoneClassifier classifier = Fixtures.classifier();

    private static Listing listing(String title, String address, String description, Geo geo, SearchScope scope) {
        return Listing.builder().source("test").externalId("1").url("u").title(title).address(address).description(description)
                .geo(geo).scope(scope).kind(OfferKind.OFFER).active(true).build();
    }

    @Test
    void sluzewAndKsawerowAreTheCore() {
        Placement placement = classifier.evaluate(listing("Lokal", "Mokotów, Ksawerów", null, null, SearchScope.MOKOTOW));

        assertThat(placement.inZone()).isTrue();
        assertThat(placement.core()).isTrue();
    }

    @Test
    void restOfMokotowAndUrsynowAreInTheRange() {
        Placement stegny = classifier.evaluate(listing("Lokal na Stegnach", "Warszawa", null, null, SearchScope.WARSAW));
        Placement kabatyPin = classifier.evaluate(listing("Lokal", "Warszawa", null, new Geo(52.1310, 21.0660, true), SearchScope.WARSAW));

        assertThat(stegny.inZone()).isTrue();
        assertThat(stegny.core()).isFalse();
        assertThat(kabatyPin.inZone()).isTrue();
        assertThat(kabatyPin.reason()).startsWith("pozycja: Ursynów");
    }

    @Test
    void wholeWarsawOffersWithoutAMentionStayOut() {
        assertThat(classifier.evaluate(listing("Lokal użytkowy", "Warszawa", "Lokal w dobrej lokalizacji.", null, SearchScope.WARSAW)))
                .satisfies(placement -> {
                    assertThat(placement.inZone()).isFalse();
                    assertThat(placement.location().known()).isFalse();
                });
        assertThat(classifier.clearlyElsewhere(listing("Biuro", "Warszawa, Wola", null, null, SearchScope.WARSAW))).isTrue();
        assertThat(classifier.clearlyElsewhere(listing("Biuro", "Warszawa", null, null, SearchScope.WARSAW))).isFalse();
    }

    @Test
    void pinInAnotherDistrictIsOutEvenFromADistrictSearch() {
        Placement placement = classifier.evaluate(listing("Lokal", "Mokotów", null, new Geo(52.2297, 21.0122, true), SearchScope.MOKOTOW));

        assertThat(placement.inZone()).isFalse();
        assertThat(placement.reason()).contains("Śródmieście");
    }
}
