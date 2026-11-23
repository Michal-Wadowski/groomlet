package ddns.wadosm.groomlet.source.adapters;

import ddns.wadosm.groomlet.Fixtures;
import ddns.wadosm.groomlet.source.DetailResult;
import ddns.wadosm.groomlet.source.Listing;
import ddns.wadosm.groomlet.source.SearchScope;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class NuxtPortalAdapterTest {

    private final NuxtPortalAdapter gratka = new NuxtPortals().gratka(Fixtures.properties());
    private final NuxtPortalAdapter morizon = new NuxtPortals().morizon(Fixtures.properties());

    @Test
    void readsGratkaSearchAndStopsWhenAPageBringsNothingNew() {
        Fixtures.FakeFetcher fetcher = new Fixtures.FakeFetcher().on("gratka.pl/nieruchomosci/lokale-uzytkowe", "gratka-list.html");

        List<Listing> listings = gratka.search(fetcher, SearchScope.MOKOTOW);

        assertThat(fetcher.requested()).hasSize(2);
        assertThat(listings).hasSize(35);
        assertThat(listings.getFirst()).satisfies(listing -> {
            assertThat(listing.id()).isEqualTo("gratka:49671387");
            assertThat(listing.price()).isEqualTo(4950.0);
            assertThat(listing.area()).isEqualTo(33.0);
            assertThat(listing.address()).isEqualTo("Wałbrzyska, Mokotów");
        });
    }

    @Test
    void pagePastTheLastIsTheEnd() {
        Fixtures.FakeFetcher fetcher = new Fixtures.FakeFetcher()
                .on("&page=2", new ddns.wadosm.groomlet.source.Page(404, "", "https://www.morizon.pl/x"))
                .on("morizon.pl/do-wynajecia", "morizon-list.html");

        List<Listing> listings = morizon.search(fetcher, SearchScope.MOKOTOW);

        assertThat(listings).hasSize(19);
        assertThat(fetcher.requested()).hasSize(2);
    }

    @Test
    void completesGratkaOfferFromNuxtData() {
        Listing listed = gratka.searchPage(Pages.document(Fixtures.page("gratka-list.html", "https://gratka.pl/x"))).getFirst();
        Fixtures.FakeFetcher fetcher = new Fixtures.FakeFetcher().on("", Fixtures.page("gratka-detail.html", listed.url()));

        DetailResult result = gratka.detail(fetcher, listed);

        assertThat(result).isInstanceOfSatisfying(DetailResult.Found.class, found -> {
            Listing listing = found.listing();
            assertThat(listing.title()).isEqualTo("Lokal 33 m² z witryną na przystanek Walbrzyska 48A");
            assertThat(listing.images()).hasSize(6).allMatch(url -> url.contains("/3x2_l:fill_and_crop/"));
            assertThat(listing.geo().precise()).isTrue();
            assertThat(listing.postedAt()).isEqualTo(Instant.parse("2026-11-11T23:00:00Z"));
            assertThat(listing.description()).contains("Wałbrzyskiej 48A");
        });
    }

    @Test
    void morizonPointWithoutStreetIsNotPrecise() {
        Listing listed = morizon.searchPage(Pages.document(Fixtures.page("morizon-list.html", "https://www.morizon.pl/x"))).getFirst();

        Listing listing = morizon.completed(listed, morizon.propertyData(Pages.document(Fixtures.page("morizon-detail.html", listed.url()))).orElseThrow());

        assertThat(listing.address()).isEqualTo("Ksawerów, Mokotów");
        assertThat(listing.geo().precise()).isFalse();
        assertThat(listing.images()).hasSize(5);
    }
}
