package ddns.wadosm.groomlet.group;

import ddns.wadosm.groomlet.offer.Offer;
import ddns.wadosm.groomlet.source.Geo;
import ddns.wadosm.groomlet.source.Listing;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class OfferSimilarityTest {

    private static final String TEXT = "Twój biznes w miejscu, które klienci mijają każdego dnia! Do wynajęcia lokal użytkowy o powierzchni "
            + "33 m² w pawilonie na bazarku przy ul. Wałbrzyskiej 48A (Mokotów). Lokal jest widoczny z przystanku autobusowego "
            + "na ul. Puławskiej, jednej z najbardziej ruchliwych arterii Warszawy.";
    private static final String OTHER_TEXT = "Nowoczesne biuro w kameralnym budynku z recepcją i ochroną, dostępne od zaraz, z miejscem "
            + "parkingowym w garażu podziemnym, klimatyzacją, światłowodem oraz kuchnią wspólną na piętrze. Zapraszam do kontaktu.";

    private static Offer offer(String id, Double price, Double area, String address, String description, Geo geo, List<Long> hashes) {
        Listing listing = Listing.builder().source(id).externalId(id).url("u").price(price).area(area).address(address)
                .description(description).geo(geo).active(true).build();
        return Offer.builder().id(id).listing(listing).firstSeenAt(Instant.EPOCH).lastSeenAt(Instant.EPOCH).active(true)
                .imageHashes(hashes).build();
    }

    private record OfferBuilder(String source, String id, Double price, Double area, String description) {

        OfferBuilder(String source, String id, Double price, Double area) {
            this(source, id, price, area, null);
        }

        OfferBuilder text(String text) {
            return new OfferBuilder(source, id, price, area, text);
        }

        Offer build() {
            Listing listing = Listing.builder().source(source).externalId(id).url("u").price(price).area(area).address("x")
                    .description(description).active(true).build();
            return Offer.builder().id(listing.id()).listing(listing).firstSeenAt(Instant.EPOCH).lastSeenAt(Instant.EPOCH).active(true).build();
        }
    }

    @Test
    void sameDescriptionOnTwoPortals() {
        Offer gratka = offer("gratka", 4950.0, 33.0, "Wałbrzyska", TEXT, null, List.of());
        Offer lento = offer("lento", 4950.0, 33.0, "Warszawa (Mokotów)", TEXT + " Zapraszam.", null, List.of());

        assertThat(OfferSimilarity.compare(gratka, lento).duplicate()).isTrue();
    }

    @Test
    void samePortalSameTemplateNeedsTheSameFigures() {
        Offer small = new OfferBuilder("domiporta", "1", 2110.0, 32.46).text(TEXT).build();
        Offer other = new OfferBuilder("domiporta", "2", 2310.0, 33.0).text(TEXT).build();
        Offer repeated = new OfferBuilder("domiporta", "3", 2110.0, 32.46).text(TEXT).build();

        assertThat(OfferSimilarity.compare(small, other).duplicate()).isFalse();
        assertThat(OfferSimilarity.compare(small, repeated).duplicate()).isTrue();
    }

    @Test
    void sameTemplateButDifferentAreaIsAnotherUnit() {
        Offer small = offer("a", 7482.0, 129.0, "Rakowiecka", TEXT, null, List.of());
        Offer large = offer("b", 9048.0, 156.0, "Rakowiecka", TEXT, null, List.of());

        assertThat(OfferSimilarity.compare(small, large).duplicate()).isFalse();
    }

    @Test
    void sharedPhotoEvenWithDifferentText() {
        Offer first = offer("a", 4000.0, 40.0, "x", TEXT, null, List.of(0x0F0F_F0F0_1234_5678L));
        Offer second = offer("b", 4100.0, 40.0, "y", OTHER_TEXT, null, List.of(0x0F0F_F0F0_1234_5679L));

        assertThat(OfferSimilarity.compare(first, second).duplicate()).isTrue();
    }

    @Test
    void sameAreaPriceAndStreetWithoutTextOrPhotos() {
        Offer first = offer("a", 4950.0, 33.0, "Wałbrzyska, Mokotów", null, null, List.of());
        Offer second = offer("b", 5000.0, 33.0, "ul. Wałbrzyska 48A", null, null, List.of());
        Offer elsewhere = offer("c", 4950.0, 33.0, "Odyńca, Mokotów", null, null, List.of());

        assertThat(OfferSimilarity.compare(first, second).duplicate()).isTrue();
        assertThat(OfferSimilarity.compare(first, elsewhere).duplicate()).isFalse();
    }

    @Test
    void precisePositionsFarApartAreNeverTheSame() {
        Offer first = offer("a", 4950.0, 33.0, "x", TEXT, new Geo(52.174, 21.020, true), List.of());
        Offer second = offer("b", 4950.0, 33.0, "x", TEXT, new Geo(52.199, 21.046, true), List.of());

        assertThat(OfferSimilarity.compare(first, second).duplicate()).isFalse();
    }
}
