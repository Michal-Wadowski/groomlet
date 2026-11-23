package ddns.wadosm.groomlet.enrich;

import ddns.wadosm.groomlet.Fixtures;
import ddns.wadosm.groomlet.offer.InMemoryStores;
import ddns.wadosm.groomlet.offer.Offer;
import ddns.wadosm.groomlet.source.Listing;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.doThrow;

class EnrichmentServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-24T10:00:00Z");

    private final InMemoryStores.Offers offers = new InMemoryStores.Offers();
    private final InMemoryStores.Enrichments store = new InMemoryStores.Enrichments();
    private final FactsExtractor extractor = spy(new FactsExtractor());
    private final EnrichmentService service = new EnrichmentService(offers, store, extractor, Fixtures.properties(), Clock.fixed(NOW, ZoneOffset.UTC));

    private Offer offer(String id, String description) {
        Offer offer = Offer.builder().id("test:" + id).firstSeenAt(NOW).lastSeenAt(NOW).active(true).areaInRange(true).inZone(true)
                .listing(Listing.builder().source("test").externalId(id).url("u").title("Lokal " + id).description(description)
                        .postedAt(NOW).active(true).build())
                .build();
        offers.save(offer);
        return offer;
    }

    @Test
    void readsNewOffersOnceAndAgainWhenTheTextChanges() {
        Offer offer = offer("a", "Lokal na parterze, wejście z ulicy, witryna.");
        offer("b", "Biuro na 2 piętrze, toalety w częściach wspólnych.");

        assertThat(service.runBatch()).isEqualTo(2);
        assertThat(store.find("test:a").orElseThrow().facts()).satisfies(facts -> {
            assertThat(facts.floor()).isEqualTo(OfferFacts.Floor.GROUND);
            assertThat(facts.streetEntrance()).isTrue();
            assertThat(facts.shopWindow()).isTrue();
        });
        assertThat(store.find("test:b").orElseThrow().facts().toilet()).isFalse();
        assertThat(service.runBatch()).isZero();

        offers.save(offer.withListing(offer.listing().withDescription("Lokal w suterenie.")));
        assertThat(service.progress().pending()).isEqualTo(1);
        assertThat(service.runBatch()).isEqualTo(1);
        assertThat(store.find("test:a").orElseThrow().facts().floor()).isEqualTo(OfferFacts.Floor.BASEMENT);
        assertThat(service.progress()).satisfies(progress -> {
            assertThat(progress.done()).isEqualTo(2);
            assertThat(progress.pending()).isZero();
            assertThat(progress.version()).isEqualTo(FactsExtractor.VERSION);
        });
    }

    @Test
    void aFailedReadingIsStoredAndNotRepeatedForTheSameText() {
        offer("a", "Opis");
        doThrow(new IllegalStateException("bug")).when(extractor).extract(any(), anyString());

        service.runBatch();

        assertThat(store.find("test:a").orElseThrow().done()).isFalse();
        assertThat(service.progress().failed()).isEqualTo(1);
        assertThat(service.progress().lastError()).contains("bug");
        assertThat(service.runBatch()).isZero();
    }

    @Test
    void offersOutsideTheRangeOrEndedAreNotReadAndRemovedOffersLoseTheirFacts() {
        offers.save(offer("out", "Opis").withInZone(false));
        offers.save(offer("ended", "Opis 2").withActive(false));

        assertThat(service.runBatch()).isZero();
        assertThat(store.all()).isEmpty();
    }
}
