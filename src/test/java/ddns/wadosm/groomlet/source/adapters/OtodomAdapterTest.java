package ddns.wadosm.groomlet.source.adapters;

import ddns.wadosm.groomlet.Fixtures;
import ddns.wadosm.groomlet.source.DetailResult;
import ddns.wadosm.groomlet.source.Listing;
import ddns.wadosm.groomlet.source.SearchScope;
import ddns.wadosm.groomlet.source.Page;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class OtodomAdapterTest {

    private final OtodomAdapter adapter = new OtodomAdapter(Fixtures.properties());

    @Test
    void readsSearchResultsWithAreaFilterInTheUrl() {
        Fixtures.FakeFetcher fetcher = new Fixtures.FakeFetcher().on("otodom.pl/pl/wyniki", "otodom-list.html");

        List<Listing> listings = adapter.search(fetcher, SearchScope.MOKOTOW);

        assertThat(fetcher.requested()).singleElement().asString().contains("areaMin=25", "areaMax=60", "by=LATEST");
        assertThat(listings).hasSize(32);
        assertThat(listings.get(1)).satisfies(listing -> {
            assertThat(listing.id()).isEqualTo("otodom:68625094");
            assertThat(listing.title()).contains("Metro Wilanowska");
            assertThat(listing.price()).isEqualTo(5000.0);
            assertThat(listing.area()).isEqualTo(41.25);
            assertThat(listing.address()).isEqualTo("al. Niepodległości 18");
            assertThat(listing.images()).isNotEmpty();
            assertThat(listing.complete()).isFalse();
        });
    }

    @Test
    void completesAnOfferFromItsPage() {
        Listing listed = adapter.search(new Fixtures.FakeFetcher().on("otodom.pl/pl/wyniki", "otodom-list.html"), SearchScope.MOKOTOW).getFirst();
        Fixtures.FakeFetcher fetcher = new Fixtures.FakeFetcher()
                .on("/oferta/", Fixtures.page("otodom-detail.html", listed.url()));

        DetailResult result = adapter.detail(fetcher, listed);

        assertThat(result).isInstanceOfSatisfying(DetailResult.Found.class, found -> {
            Listing listing = found.listing();
            assertThat(listing.complete()).isTrue();
            assertThat(listing.description()).startsWith("LOKAL USŁUGOWY DO WYNAJĘCIA – UL. BOKSERSKA 73");
            assertThat(listing.geo()).satisfies(geo -> {
                assertThat(geo.lat()).isEqualTo(52.17133);
                assertThat(geo.precise()).isTrue();
            });
            assertThat(listing.images()).hasSize(12);
            assertThat(listing.address()).contains("Służewiec");
        });
    }

    @Test
    void photosOfNewerOfferPagesComeFromTheirUrl() {
        Listing listed = Listing.builder().source("otodom").externalId("68648445").active(true)
                .url("https://www.otodom.pl/pl/oferta/co-working-space-przy-metro-wilanowska-mokotow-ID4E2AZ").build();
        Fixtures.FakeFetcher fetcher = new Fixtures.FakeFetcher().on("/oferta/", Fixtures.page("otodom-detail-url-images.html", listed.url()));

        DetailResult result = adapter.detail(fetcher, listed);

        assertThat(result).isInstanceOfSatisfying(DetailResult.Found.class, found -> assertThat(found.listing().images())
                .hasSize(12).allMatch(url -> url.startsWith("https://ireland.apollo.olxcdn.com/")));
    }

    @Test
    void removedOfferIsGone() {
        Listing listed = adapter.search(new Fixtures.FakeFetcher().on("otodom.pl/pl/wyniki", "otodom-list.html"), SearchScope.MOKOTOW).getFirst();

        DetailResult result = adapter.detail(new Fixtures.FakeFetcher().on("/oferta/", new Page(410, "", listed.url())), listed);

        assertThat(result).isInstanceOf(DetailResult.Gone.class);
    }
}
