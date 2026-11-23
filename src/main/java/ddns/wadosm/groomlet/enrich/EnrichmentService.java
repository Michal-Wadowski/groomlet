package ddns.wadosm.groomlet.enrich;

import ddns.wadosm.groomlet.GroomletProperties;
import ddns.wadosm.groomlet.offer.Offer;
import ddns.wadosm.groomlet.offer.OfferStore;
import io.micronaut.core.annotation.Nullable;
import io.micronaut.serde.annotation.Serdeable;
import jakarta.inject.Singleton;
import lombok.extern.slf4j.Slf4j;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Reads the facts of offers ({@link FactsExtractor}) in the background and stores them apart from the offers: the
 * crawl stores and shows offers at once, their facts appear at the next tick.
 * <ul>
 *     <li>Only active offers in the range and the area range.</li>
 *     <li>An offer is read again only when its text changes (another description, other boilerplate) or the rules do
 *     ({@link FactsExtractor#VERSION}).</li>
 *     <li>A reading that fails (a bug in a rule) is stored as failed and tried again only with a new text or rules.</li>
 * </ul>
 */
@Slf4j
@Singleton
public class EnrichmentService {

    private final OfferStore offers;
    private final EnrichmentStore store;
    private final FactsExtractor extractor;
    private final Clock clock;
    private final boolean enabled;
    private final AtomicBoolean running = new AtomicBoolean();
    private volatile String lastError;

    public EnrichmentService(OfferStore offers, EnrichmentStore store, FactsExtractor extractor, GroomletProperties properties, Clock clock) {
        this.offers = offers;
        this.store = store;
        this.extractor = extractor;
        this.enabled = properties.facts().enabled();
        this.clock = clock;
    }

    @Serdeable
    public record Progress(boolean enabled, boolean running, int done, int pending, int failed, @Nullable Instant lastAt,
                           @Nullable String lastError, String version) {
    }

    private record Work(Offer offer, String input, String hash) {
    }

    public Progress progress() {
        Map<String, Enrichment> stored = byOffer();
        List<Work> wanted = wanted();
        int done = (int) wanted.stream().filter(work -> current(work, stored).filter(Enrichment::done).isPresent()).count();
        int failed = (int) wanted.stream().filter(work -> current(work, stored).filter(enrichment -> !enrichment.done()).isPresent()).count();
        int pending = wanted.size() - done - failed;
        Instant lastAt = stored.values().stream().map(Enrichment::processedAt).max(Comparator.naturalOrder()).orElse(null);
        return new Progress(enabled, running.get(), done, pending, failed, lastAt, lastError, extractor.version());
    }

    /**
     * Reads every offer whose text or rules changed since its last reading.
     *
     * @return the number of offers read
     */
    public int runBatch() {
        if (!running.compareAndSet(false, true)) {
            return 0;
        }
        try {
            removeOrphans();
            Map<String, Enrichment> stored = byOffer();
            List<Work> due = wanted().stream().filter(work -> current(work, stored).isEmpty()).toList();
            due.forEach(this::read);
            if (!due.isEmpty()) {
                log.info("Read the facts of {} offers", due.size());
            }
            return due.size();
        } finally {
            running.set(false);
        }
    }

    private void read(Work work) {
        Instant started = clock.instant();
        String id = work.offer().id();
        try {
            OfferFacts facts = extractor.extract(work.offer().listing(), work.input());
            store.save(new Enrichment(id, work.hash(), Enrichment.Status.DONE, 0, clock.instant(), extractor.version(),
                    Duration.between(started, clock.instant()).toMillis(), null, facts));
            log.debug("{}: {}", id, facts);
        } catch (RuntimeException e) {
            log.warn("{}: reading the facts failed", id, e);
            lastError = id + ": " + e.getMessage();
            store.save(new Enrichment(id, work.hash(), Enrichment.Status.FAILED, 1, clock.instant(), extractor.version(),
                    Duration.between(started, clock.instant()).toMillis(), e.getMessage(), null));
        }
    }

    /** The stored reading of this very text with these rules. */
    private static Optional<Enrichment> current(Work work, Map<String, Enrichment> stored) {
        return Optional.ofNullable(stored.get(work.offer().id())).filter(enrichment -> enrichment.inputHash().equals(work.hash()));
    }

    /**
     * Offers to read, with their text: boilerplate is found across all offers, so each text depends on the others.
     */
    private List<Work> wanted() {
        List<Offer> all = offers.all();
        Set<String> boilerplate = OfferText.boilerplate(all);
        return all.stream()
                .filter(offer -> offer.active() && offer.inZone() && offer.areaInRange())
                .map(offer -> {
                    String input = extractor.input(offer.listing(), boilerplate);
                    return new Work(offer, input, extractor.hash(input));
                })
                .toList();
    }

    private Map<String, Enrichment> byOffer() {
        return store.all().stream().collect(Collectors.toMap(Enrichment::offerId, Function.identity()));
    }

    private void removeOrphans() {
        Set<String> existing = offers.all().stream().map(Offer::id).collect(Collectors.toSet());
        store.delete(store.all().stream().map(Enrichment::offerId).filter(id -> !existing.contains(id)).toList());
    }
}
