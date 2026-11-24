package ddns.wadosm.groomlet.crawl;

import ddns.wadosm.groomlet.Fixtures;
import ddns.wadosm.groomlet.group.GroupService;
import ddns.wadosm.groomlet.http.FetcherFactory;
import ddns.wadosm.groomlet.image.ImageFingerprints;
import ddns.wadosm.groomlet.offer.InMemoryStores;
import ddns.wadosm.groomlet.offer.Offer;
import ddns.wadosm.groomlet.source.DetailResult;
import ddns.wadosm.groomlet.source.FetchException;
import ddns.wadosm.groomlet.source.Fetcher;
import ddns.wadosm.groomlet.source.Geo;
import ddns.wadosm.groomlet.source.Listing;
import ddns.wadosm.groomlet.source.SourceAdapter;
import ddns.wadosm.groomlet.source.SearchScope;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.random.RandomGenerator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CrawlServiceTest {

    private static final String PHOTO = "https://img/new";

    private static final Instant NOW = Instant.parse("2026-11-15T10:00:00Z");
    private static final Geo SLUZEW = new Geo(52.1734, 21.0251, true);
    private static final Geo FAR_AWAY = new Geo(52.2297, 21.0122, true);

    private final InMemoryStores.Offers offers = new InMemoryStores.Offers();
    private final InMemoryStores.Groups groups = new InMemoryStores.Groups();
    private final InMemoryStores.State state = new InMemoryStores.State();
    private final ImageFingerprints fingerprints = mock(ImageFingerprints.class);
    private final FetcherFactory fetchers = mock(FetcherFactory.class);
    private final FakeAdapter adapter = new FakeAdapter();
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private CrawlService crawl;

    @BeforeEach
    void setUp() {
        when(fetchers.create()).thenReturn(new Fixtures.FakeFetcher());
        when(fingerprints.of(anyList())).thenReturn(List.of(42L));
        crawl = new CrawlService(List.of(adapter), offers, state, new GroupService(offers, groups, clock), Fixtures.classifier(), fingerprints,
                fetchers, Fixtures.properties(), clock, RandomGenerator.of("L64X128MixRandom"));
    }

    private static Listing listed(String id, Double area) {
        return Listing.builder().source(FakeAdapter.ID).externalId(id).url("https://fake/" + id).title("Lokal " + id).price(4000.0)
                .area(area).images(List.of("https://img/" + id)).active(true).build();
    }

    @Test
    void wholeWarsawSearchKeepsOnlyOffersThatSayMokotowOrUrsynow() {
        Listing inBothSearches = listed("1", 40.0);
        adapter.results.add(inBothSearches);
        adapter.details.put("1", inBothSearches.withGeo(SLUZEW).withComplete(true));
        adapter.warsawResults.add(inBothSearches);
        adapter.warsawResults.add(listed("2", 40.0).withAddress("Warszawa, Wola"));
        adapter.warsawResults.add(listed("3", 40.0).withAddress("Warszawa"));
        adapter.details.put("3", listed("3", 40.0).withAddress("Warszawa").withDescription("Lokal na Ursynowie, blisko metra.")
                .withComplete(true));
        adapter.warsawResults.add(listed("4", 40.0).withAddress("Warszawa"));
        adapter.details.put("4", listed("4", 40.0).withAddress("Warszawa").withDescription("Lokal w centrum.").withComplete(true));

        SourceRun run = crawl.crawlSource(adapter);

        assertThat(run.elsewhere()).isEqualTo(1);
        assertThat(adapter.detailCalls).containsExactlyInAnyOrder("1", "3", "4");
        assertThat(offers.find("fake:1").orElseThrow().listing().scope()).isEqualTo(SearchScope.MOKOTOW);
        assertThat(offers.find("fake:2")).isEmpty();
        assertThat(offers.find("fake:3").orElseThrow()).satisfies(offer -> {
            assertThat(offer.inZone()).isTrue();
            assertThat(offer.location().district()).isEqualTo("Ursynów");
            assertThat(offer.listing().scope()).isEqualTo(SearchScope.WARSAW);
        });
        assertThat(offers.find("fake:4").orElseThrow().inZone()).isFalse();
    }

    @Test
    void newOfferIsCompletedFilteredByZoneAndGrouped() {
        adapter.results.add(listed("1", 40.0));
        adapter.results.add(listed("2", 45.0));
        adapter.details.put("1", listed("1", 40.0).withGeo(SLUZEW).withComplete(true));
        adapter.details.put("2", listed("2", 45.0).withGeo(FAR_AWAY).withComplete(true));

        SourceRun run = crawl.crawlSource(adapter);

        assertThat(run.ok()).isTrue();
        assertThat(run.added()).isEqualTo(2);
        assertThat(run.inZone()).isEqualTo(1);
        assertThat(offers.find("fake:1").orElseThrow()).satisfies(offer -> {
            assertThat(offer.inZone()).isTrue();
            assertThat(offer.hashes()).containsExactly(42L);
            assertThat(offer.groupId()).isNotNull();
        });
        assertThat(offers.find("fake:2").orElseThrow()).satisfies(offer -> {
            assertThat(offer.inZone()).isFalse();
            assertThat(offer.hashes()).isEmpty();
        });
    }

    @Test
    void offerOutsideTheAreaRangeIsNotEvenOpened() {
        adapter.results.add(listed("1", 120.0));

        crawl.crawlSource(adapter);

        assertThat(adapter.detailCalls).isEmpty();
        assertThat(offers.all()).isEmpty();
    }

    @Test
    void knownOfferWithTheSamePriceIsNotOpenedAgain() {
        adapter.results.add(listed("1", 40.0));
        adapter.details.put("1", listed("1", 40.0).withGeo(SLUZEW).withComplete(true).withDescription("Opis"));
        crawl.crawlSource(adapter);

        crawl.crawlSource(adapter);

        assertThat(adapter.detailCalls).containsExactly("1");
        assertThat(offers.find("fake:1").orElseThrow().listing().description()).isEqualTo("Opis");
    }

    @Test
    void knownOfferWithoutPhotosIsOpenedAgain() {
        adapter.results.add(listed("1", 40.0));
        adapter.details.put("1", listed("1", 40.0).withGeo(SLUZEW).withComplete(true).withImages(List.of()));
        crawl.crawlSource(adapter);
        adapter.details.put("1", listed("1", 40.0).withGeo(SLUZEW).withComplete(true).withImages(List.of(PHOTO)));

        crawl.crawlSource(adapter);

        assertThat(adapter.detailCalls).containsExactly("1", "1");
        assertThat(offers.find("fake:1").orElseThrow().listing().images()).containsExactly(PHOTO);
    }

    @Test
    void refreshReadsTheStoredOffersPageAgain() {
        adapter.results.add(listed("1", 40.0));
        adapter.details.put("1", listed("1", 40.0).withGeo(SLUZEW).withComplete(true).withDescription("Krótki"));
        crawl.crawlSource(adapter);
        adapter.details.put("1", listed("1", 40.0).withGeo(SLUZEW).withComplete(true).withDescription("Pełny opis"));

        assertThat(crawl.refresh(List.of(offers.find("fake:1").orElseThrow()))).contains(1);

        assertThat(offers.find("fake:1").orElseThrow().listing().description()).isEqualTo("Pełny opis");
    }

    @Test
    void offerMissingFromResultsIsCheckedAndEndedWhenGone() {
        adapter.results.add(listed("1", 40.0));
        adapter.details.put("1", listed("1", 40.0).withGeo(SLUZEW).withComplete(true));
        crawl.crawlSource(adapter);
        adapter.results.clear();
        adapter.details.remove("1");

        crawl.crawlSource(adapter);
        assertThat(offers.find("fake:1").orElseThrow().active()).isTrue();

        SourceRun run = crawl.crawlSource(adapter);

        assertThat(run.ended()).isEqualTo(1);
        assertThat(offers.find("fake:1").orElseThrow()).satisfies(offer -> {
            assertThat(offer.active()).isFalse();
            assertThat(offer.inactiveReason()).isEqualTo("usunięte");
        });
    }

    @Test
    void portalWhoseSearchListsEverythingIsNeverAskedAboutMissingOffers() {
        adapter.complete = true;
        adapter.results.add(listed("1", 40.0).withGeo(SLUZEW).withComplete(true));
        crawl.crawlSource(adapter);
        adapter.results.clear();

        crawl.crawlSource(adapter);
        SourceRun run = crawl.crawlSource(adapter);

        assertThat(adapter.detailCalls).isEmpty();
        assertThat(run.ended()).isEqualTo(1);
        assertThat(offers.find("fake:1").orElseThrow().inactiveReason()).isEqualTo("zniknęło z wyników wyszukiwania");
    }

    @Test
    void failedSearchEndsNothing() {
        adapter.results.add(listed("1", 40.0));
        adapter.details.put("1", listed("1", 40.0).withGeo(SLUZEW).withComplete(true));
        crawl.crawlSource(adapter);
        adapter.failSearch = true;

        SourceRun run = crawl.crawlSource(adapter);

        assertThat(run.ok()).isFalse();
        assertThat(run.error()).contains("HTTP 503");
        assertThat(offers.find("fake:1").orElseThrow().active()).isTrue();
        assertThat(offers.find("fake:1").orElseThrow().missedRuns()).isZero();
    }

    @Test
    void oldOffersAreEndedAndLongEndedOnesDeleted() {
        adapter.results.add(listed("1", 40.0));
        adapter.details.put("1", listed("1", 40.0).withGeo(SLUZEW).withComplete(true).withPostedAt(NOW.minus(200, ChronoUnit.DAYS)));

        crawl.runNow(Optional.empty());

        assertThat(offers.find("fake:1").orElseThrow().active()).isFalse();
        verify(fingerprints).of(anyList());

        Offer ended = offers.find("fake:1").orElseThrow();
        offers.save(ended.withInactiveAt(NOW.minus(61, ChronoUnit.DAYS)));
        adapter.results.clear();
        crawl.runNow(Optional.empty());

        assertThat(offers.all()).isEmpty();
        assertThat(groups.all()).isEmpty();
    }

    @Test
    void favouriteIsNeverDeleted() {
        adapter.results.add(listed("1", 40.0));
        adapter.details.put("1", listed("1", 40.0).withGeo(SLUZEW).withComplete(true));
        crawl.crawlSource(adapter);
        Offer offer = offers.find("fake:1").orElseThrow();
        new GroupService(offers, groups, clock).favorite(offer.groupId(), true);
        offers.save(offer.deactivated("usunięte", NOW.minus(100, ChronoUnit.DAYS)));
        adapter.results.clear();

        crawl.runNow(Optional.empty());

        assertThat(offers.find("fake:1")).isPresent();
        verify(fingerprints, never()).of(List.of());
    }

    static final class FakeAdapter implements SourceAdapter {

        static final String ID = "fake";
        final List<Listing> results = new ArrayList<>();
        final Map<String, Listing> details = new HashMap<>();
        final List<String> detailCalls = new ArrayList<>();
        final List<Listing> warsawResults = new ArrayList<>();
        boolean failSearch;
        boolean complete;

        @Override
        public boolean searchListsEverything() {
            return complete;
        }

        @Override
        public String id() {
            return ID;
        }

        @Override
        public String label() {
            return "Fake";
        }

        @Override
        public List<SearchScope> scopes() {
            return List.of(SearchScope.MOKOTOW, SearchScope.WARSAW);
        }

        @Override
        public List<Listing> search(Fetcher fetcher, SearchScope scope) {
            if (failSearch) {
                throw new FetchException("HTTP 503 for https://fake/search");
            }
            return scope == SearchScope.WARSAW ? List.copyOf(warsawResults) : List.copyOf(results);
        }

        @Override
        public DetailResult detail(Fetcher fetcher, Listing listing) {
            detailCalls.add(listing.externalId());
            Listing detail = details.get(listing.externalId());
            return detail == null ? new DetailResult.Gone("usunięte") : new DetailResult.Found(detail);
        }
    }
}
