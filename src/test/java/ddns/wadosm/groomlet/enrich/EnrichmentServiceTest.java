package ddns.wadosm.groomlet.enrich;

import ddns.wadosm.groomlet.Fixtures;
import ddns.wadosm.groomlet.offer.InMemoryStores;
import ddns.wadosm.groomlet.offer.Offer;
import ddns.wadosm.groomlet.source.Listing;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EnrichmentServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-23T10:00:00Z");
    private static final String REPLY = """
            {"floor":"parter","use":null,"useText":null,"streetEntrance":"tak","shopWindow":"?","water":"tak","sewage":"?",
             "toilet":"?","ventilation":"?","parking":"?","residential":"?","noSteps":"?","notes":null}""";

    private final InMemoryStores.Offers offers = new InMemoryStores.Offers();
    private final InMemoryStores.Enrichments store = new InMemoryStores.Enrichments();
    private final FactsPrompt prompt = new FactsPrompt(Fixtures.properties());
    private final LlmClient llm = mock(LlmClient.class);
    private final List<Duration> pauses = new ArrayList<>();
    private EnrichmentService service;

    @BeforeEach
    void setUp() {
        when(llm.model()).thenReturn("test-model");
        service = new EnrichmentService(offers, store, prompt, llm, Fixtures.properties(), Clock.fixed(NOW, ZoneOffset.UTC), pauses::add);
    }

    private Offer offer(String id, String description, boolean core, Instant posted) {
        Offer offer = Offer.builder().id("test:" + id).firstSeenAt(posted).lastSeenAt(posted).active(true).areaInRange(true).inZone(true)
                .core(core).listing(Listing.builder().source("test").externalId(id).url("u").title("Lokal " + id).description(description)
                        .postedAt(posted).active(true).build())
                .build();
        offers.save(offer);
        return offer;
    }

    @Test
    void readsCoreFirstThenNewestOneAtATimeWithAPauseAndTheCacheKey() {
        offer("old", "Opis A", false, NOW.minusSeconds(7200));
        offer("new", "Opis B", false, NOW.minusSeconds(60));
        offer("core", "Opis C", true, NOW.minusSeconds(99_999));
        when(llm.complete(anyString(), anyString(), anyMap(), anyString())).thenReturn(REPLY);

        assertThat(service.queue()).extracting(Offer::id).containsExactly("test:core", "test:new", "test:old");
        int read = service.runBatch();

        assertThat(read).isEqualTo(3);
        assertThat(pauses).hasSize(3).allMatch(Duration.ofSeconds(20)::equals);
        verify(llm, times(3)).complete(eq(prompt.system()), anyString(), eq(prompt.schema()), eq(prompt.cacheKey()));
        assertThat(store.find("test:new").orElseThrow().facts().floor()).isEqualTo(OfferFacts.Floor.GROUND);
        assertThat(service.queue()).isEmpty();
    }

    @Test
    void theSameTextOnAnotherPortalIsNotReadAgain() {
        Offer first = offer("a", "Ten sam opis", false, NOW);
        Offer second = offer("b", "Ten sam opis", false, NOW.minusSeconds(1));
        offers.save(second.withListing(second.listing().withTitle(first.listing().title())));
        when(llm.complete(anyString(), anyString(), anyMap(), anyString())).thenReturn(REPLY);

        service.runBatch();

        verify(llm, times(1)).complete(anyString(), anyString(), anyMap(), anyString());
        assertThat(store.find("test:b").orElseThrow().done()).isTrue();
        assertThat(pauses).hasSize(1);
    }

    @Test
    void unavailableModelStopsTheBatchWithoutCountingAnAttempt() {
        offer("a", "Opis A", false, NOW);
        offer("b", "Opis B", false, NOW.minusSeconds(1));
        when(llm.complete(anyString(), anyString(), anyMap(), anyString())).thenThrow(new LlmClient.LlmUnavailableException("down", null));

        service.runBatch();

        verify(llm, times(1)).complete(anyString(), anyString(), anyMap(), anyString());
        assertThat(store.all()).isEmpty();
        assertThat(service.progress().lastError()).isEqualTo("down");
    }

    @Test
    void failedReadingWaitsBeforeRetryAndChangedTextIsReadAgain() {
        Offer offer = offer("a", "Opis A", false, NOW);
        when(llm.complete(anyString(), anyString(), anyMap(), anyString())).thenReturn("not json");

        service.runBatch();

        assertThat(store.find("test:a").orElseThrow()).satisfies(enrichment -> {
            assertThat(enrichment.done()).isFalse();
            assertThat(enrichment.attempts()).isEqualTo(1);
        });
        assertThat(service.queue()).isEmpty();
        offers.save(offer.withListing(offer.listing().withDescription("Opis zmieniony")));
        assertThat(service.queue()).extracting(Offer::id).containsExactly("test:a");
    }

    @Test
    void offersOutsideTheRangeOrEndedAreNotRead() {
        offers.save(offer("out", "Opis", false, NOW).withInZone(false));
        offers.save(offer("ended", "Opis 2", false, NOW).withActive(false));

        service.runBatch();

        verify(llm, never()).complete(any(), any(), any(), any());
    }
}
