package ddns.wadosm.groomlet.source.adapters;

import ddns.wadosm.groomlet.Fixtures;
import ddns.wadosm.groomlet.source.DetailResult;
import ddns.wadosm.groomlet.source.Listing;
import ddns.wadosm.groomlet.source.SearchScope;
import ddns.wadosm.groomlet.source.Page;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class OlxAdapterTest {

    private final OlxAdapter adapter = new OlxAdapter(Fixtures.properties());

    @Test
    void searchResultsAreCompleteOffers() {
        Fixtures.FakeFetcher fetcher = new Fixtures.FakeFetcher().on("api/v1/offers?", "olx-list.json");

        List<Listing> listings = adapter.search(fetcher, SearchScope.MOKOTOW);

        assertThat(fetcher.requested()).singleElement().asString().contains("district_id=353", "filter_float_m%3Afrom=25");
        assertThat(listings).hasSize(21).allMatch(Listing::complete);
        assertThat(listings).filteredOn(listing -> listing.externalId().equals("1111871415")).singleElement().satisfies(listing -> {
            assertThat(listing.price()).isEqualTo(4100.0);
            assertThat(listing.area()).isEqualTo(41.0);
            assertThat(listing.geo().precise()).isTrue();
            assertThat(listing.images()).isNotEmpty().allMatch(url -> url.endsWith("s=1000x750"));
            assertThat(listing.description()).isNotBlank();
            assertThat(listing.postedAt()).isNotNull();
        });
    }

    @Test
    void approximatePinIsNotPrecise() {
        Listing first = adapter.search(new Fixtures.FakeFetcher().on("api/v1/offers?", "olx-list.json"), SearchScope.MOKOTOW).getFirst();

        assertThat(first.geo().precise()).isFalse();
    }

    @Test
    void deletedOfferIsGone() {
        Listing listing = adapter.search(new Fixtures.FakeFetcher().on("api/v1/offers?", "olx-list.json"), SearchScope.MOKOTOW).getFirst();

        DetailResult result = adapter.detail(new Fixtures.FakeFetcher().on("api/v1/offers/", new Page(404, "", "x")), listing);

        assertThat(result).isInstanceOf(DetailResult.Gone.class);
    }
}
