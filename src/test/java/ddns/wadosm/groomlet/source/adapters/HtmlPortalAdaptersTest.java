package ddns.wadosm.groomlet.source.adapters;

import ddns.wadosm.groomlet.Fixtures;
import ddns.wadosm.groomlet.source.DetailResult;
import ddns.wadosm.groomlet.source.Listing;
import ddns.wadosm.groomlet.source.SearchScope;
import ddns.wadosm.groomlet.source.OfferKind;
import ddns.wadosm.groomlet.source.SourceAdapter;
import ddns.wadosm.groomlet.zone.SearchZone;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The portals read from plain HTML (and their schema.org blocks).
 */
class HtmlPortalAdaptersTest {

    private static Listing detail(SourceAdapter adapter, Listing listed, String fixture) {
        DetailResult result = adapter.detail(new Fixtures.FakeFetcher().on("", Fixtures.page(fixture, listed.url())), listed);
        assertThat(result).isInstanceOf(DetailResult.Found.class);
        return ((DetailResult.Found) result).listing();
    }

    @Test
    void adresowo() {
        AdresowoAdapter adapter = new AdresowoAdapter();
        List<Listing> listings = adapter.searchPage(Pages.document(Fixtures.page("adresowo-list.html", "https://adresowo.pl/x")));
        Listing bobrowiecka = listings.stream().filter(listing -> listing.externalId().equals("4099106")).findFirst().orElseThrow();

        Listing listing = detail(adapter, bobrowiecka, "adresowo-detail.html");

        assertThat(listings).hasSize(39);
        assertThat(bobrowiecka.price()).isEqualTo(5000.0);
        assertThat(bobrowiecka.area()).isEqualTo(35.0);
        assertThat(listing.geo().lat()).isEqualTo(52.198785);
        assertThat(listing.description()).startsWith("Oferuję lokal na wynajem o powierzchni 35 m²");
        assertThat(listing.images()).singleElement().asString().contains("xbig");
    }

    @Test
    void nieruchomosciOnline() {
        NieruchomosciOnlineAdapter adapter = new NieruchomosciOnlineAdapter(Fixtures.properties());
        List<Listing> listings = adapter.searchPage(Pages.document(Fixtures.page("nieruchomosci-online-list.html", "https://x")));

        Listing listing = detail(adapter, listings.getFirst(), "nieruchomosci-online-detail.html");

        assertThat(listings).hasSize(41).allMatch(Listing::active);
        assertThat(NieruchomosciOnlineAdapter.total(Pages.document(Fixtures.page("nieruchomosci-online-list.html", "https://x")))).contains(46);
        assertThat(listings.getFirst().id()).isEqualTo("nieruchomosci-online:27121753");
        assertThat(listing.title()).isEqualTo("Lokal handlowy, ul. Wałbrzyska");
        assertThat(listing.geo().precise()).isTrue();
        assertThat(listing.images()).hasSize(3);
        assertThat(listing.description()).startsWith("Twój biznes w miejscu");
    }

    @Test
    void domiporta() {
        DomiportaAdapter adapter = new DomiportaAdapter(Fixtures.properties());
        List<Listing> listings = adapter.searchPage(Pages.document(Fixtures.page("domiporta-list.html", "https://www.domiporta.pl/x")));

        Listing listing = detail(adapter, listings.getFirst(), "domiporta-detail.html");

        assertThat(listings).hasSize(36);
        assertThat(listings.getFirst().area()).isEqualTo(44.0);
        assertThat(listings.getFirst().price()).isEqualTo(3500.0);
        assertThat(listing.geo().lat()).isEqualTo(52.1939874);
        assertThat(listing.postedAt()).isEqualTo(Instant.parse("2026-08-12T22:00:00Z"));
        assertThat(listing.images()).hasSizeGreaterThan(3);
        assertThat(listing.description()).startsWith("Do wynajęcia lokal użytkowy o powierzchni 44 m²");
    }

    @Test
    void lentoDropsPromotedAdsFromElsewhere() {
        LentoAdapter adapter = new LentoAdapter();
        List<Listing> listings = adapter.searchPage(Pages.document(Fixtures.page("lento-list.html", "https://warszawa.lento.pl/x")), SearchScope.MOKOTOW);
        Listing walbrzyska = listings.stream().filter(listing -> listing.externalId().equals("16326343")).findFirst().orElseThrow();

        Listing listing = detail(adapter, walbrzyska, "lento-detail.html");

        assertThat(listings).hasSize(35).allMatch(found -> found.address().contains("Mokotów"));
        assertThat(walbrzyska.area()).isEqualTo(33.0);
        assertThat(walbrzyska.images()).isNotEmpty();
        assertThat(listing.images()).hasSize(6);
        assertThat(listing.geo().precise()).isFalse();
        assertThat(listing.postedAt()).isEqualTo(Instant.parse("2026-11-12T23:00:00Z"));
    }

    @Test
    void sprzedajemy() {
        SprzedajemyAdapter adapter = new SprzedajemyAdapter();
        List<Listing> listings = adapter.searchPage(Pages.document(Fixtures.page("sprzedajemy-list.html", "https://sprzedajemy.pl/x")));
        Listing niepodleglosci = listings.stream().filter(listing -> listing.externalId().equals("73463408")).findFirst().orElseThrow();

        Listing listing = detail(adapter, niepodleglosci, "sprzedajemy-detail.html");

        assertThat(listings).hasSize(30);
        assertThat(listings.getFirst().postedAt()).isEqualTo(Instant.parse("2026-11-15T05:37:36Z"));
        assertThat(niepodleglosci.area()).isEqualTo(30.0);
        assertThat(listing.description()).startsWith("Biuro serwisowane dla 3 osób");
        assertThat(listing.images()).hasSizeGreaterThan(3).allMatch(url -> url.contains("/1000x901c/"));
    }

    @Test
    void szybkoAreaFromPriceRatioThenOfferNameAndFullDescriptionFromThePage() {
        SzybkoAdapter adapter = new SzybkoAdapter();
        List<Listing> listings = adapter.searchPage(Pages.document(Fixtures.page("szybko-list.html", "https://szybko.pl/x")));

        Listing listing = detail(adapter, listings.getFirst(), "szybko-detail.html");

        assertThat(listings).hasSize(12);
        assertThat(listings.getFirst().area()).isEqualTo(110.0);
        assertThat(listing.area()).isEqualTo(110.0);
        assertThat(listing.images()).isEmpty();
        assertThat(listing.description()).startsWith("Wynajme magazyn 110m2 parter rampa").contains("DUŻE DRZWI WJAZDOWE")
                .doesNotContain("Oferta aktualna", "Pokaż więcej");
        assertThat(listing.attributes()).containsEntry("Piętro", "parter / 4").containsEntry("Liczba pokoi", "1")
                .doesNotContainKeys("Numer ogłoszenia w Szybko.pl", "Data publikacji");
    }

    @Test
    void szybkoTakesOnlyTheOffersOwnPhotosNotThoseOfSimilarOffers() {
        Listing listed = Listing.builder().source("szybko").externalId("16006885").active(true)
                .url("https://szybko.pl/o/na-wynajem/nieruchomosci-komercyjne/Warszawa+Mokot%C3%B3w/oferta-16006885").build();

        Listing listing = detail(new SzybkoAdapter(), listed, "szybko-detail-photo.html");

        assertThat(listing.images()).singleElement().asString()
                .startsWith("https://mediaproxy.szybko.pl/1180x600/photo/asset/016/006/885/").contains("?signature=");
    }

    @Test
    void etoKeepsOnlyMokotowAndZoneNoticesWithoutRenewalsAndGarages() {
        EtoAdapter adapter = new EtoAdapter(Fixtures.zone());

        List<Listing> listings = adapter.searchPage(Pages.document(Fixtures.page("eto-list.html", "https://eto.um.warszawa.pl/x")));

        assertThat(listings).singleElement().satisfies(listing -> {
            assertThat(listing.title()).contains("Al. Niepodległości 154");
            assertThat(listing.kind()).isEqualTo(OfferKind.NOTICE);
            assertThat(listing.expiresAt()).isEqualTo(Instant.parse("2026-11-24T22:59:59Z"));
        });
    }
}
