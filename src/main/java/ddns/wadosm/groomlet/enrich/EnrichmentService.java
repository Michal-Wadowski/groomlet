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
 * Reads offers with the language model, incrementally and in the background: the crawl stores and shows offers at
 * once, their facts appear when read.
 * <ul>
 *     <li>Only active offers in the range and the area range, Służew/Ksawerów first, then newest first.</li>
 *     <li>One request at a time, a pause after each, at most {@code batch} long per tick: the model (~10 tokens/s on a
 *     phone) is shared with other users.</li>
 *     <li>A text read once is never read again: the same ad on another portal reuses that reading (same input hash);
 *     a changed description or prompt makes a new one.</li>
 *     <li>An unreachable or overloaded model stops the batch without counting against the offer; a failed reading is
 *     retried after {@code retry-after}, at most {@code max-attempts} times.</li>
 * </ul>
 */
@Slf4j
@Singleton
public class EnrichmentService {

    private final OfferStore offers;
    private final EnrichmentStore store;
    private final FactsPrompt prompt;
    private final LlmClient llm;
    private final GroomletProperties.Llm properties;
    private final Clock clock;
    private final Sleeper sleeper;
    private final AtomicBoolean running = new AtomicBoolean();
    private volatile String lastError;

    public EnrichmentService(OfferStore offers, EnrichmentStore store, FactsPrompt prompt, LlmClient llm, GroomletProperties properties,
                             Clock clock, Sleeper sleeper) {
        this.offers = offers;
        this.store = store;
        this.prompt = prompt;
        this.llm = llm;
        this.properties = properties.llm();
        this.clock = clock;
        this.sleeper = sleeper;
    }

    @Serdeable
    public record Progress(boolean enabled, boolean running, int done, int pending, int failed, @Nullable Instant lastAt,
                           @Nullable String lastError, String model) {
    }

    public Progress progress() {
        List<Offer> wanted = wanted();
        Map<String, Enrichment> stored = byOffer();
        Instant now = clock.instant();
        int done = (int) wanted.stream().filter(offer -> Optional.ofNullable(stored.get(offer.id())).filter(Enrichment::done).isPresent()).count();
        int failed = (int) wanted.stream().filter(offer -> Optional.ofNullable(stored.get(offer.id()))
                .filter(enrichment -> !enrichment.done() && enrichment.attempts() >= properties.maxAttempts()).isPresent()).count();
        int pending = (int) wanted.stream().filter(offer -> due(offer, stored.get(offer.id()), now)).count();
        Instant lastAt = stored.values().stream().map(Enrichment::processedAt).max(Comparator.naturalOrder()).orElse(null);
        return new Progress(properties.enabled(), running.get(), done, pending, failed, lastAt, lastError, llm.model());
    }

    /**
     * Reads due offers until none is left or the batch time is up.
     *
     * @return the number of offers read
     */
    public int runBatch() {
        if (!running.compareAndSet(false, true)) {
            return 0;
        }
        try {
            removeOrphans();
            Instant deadline = clock.instant().plus(properties.batch());
            int read = 0;
            for (Offer offer : queue()) {
                if (!clock.instant().isBefore(deadline)) {
                    break;
                }
                Outcome outcome = read(offer);
                if (outcome == Outcome.UNAVAILABLE) {
                    break;
                }
                read++;
                if (outcome == Outcome.ASKED_MODEL) {
                    sleeper.sleep(properties.pause());
                }
            }
            if (read > 0) {
                log.info("Read {} offers with the language model", read);
            }
            return read;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return 0;
        } finally {
            running.set(false);
        }
    }

    List<Offer> queue() {
        Map<String, Enrichment> stored = byOffer();
        Instant now = clock.instant();
        return wanted().stream()
                .filter(offer -> due(offer, stored.get(offer.id()), now))
                .sorted(Comparator.comparing(Offer::core).reversed().thenComparing(Offer::publishedAt, Comparator.reverseOrder()))
                .toList();
    }

    private Outcome read(Offer offer) {
        String input = prompt.input(offer.listing());
        String hash = prompt.hash(input);
        Optional<Enrichment> previous = store.find(offer.id());
        Optional<Enrichment> same = store.doneWithHash(hash);
        if (same.isPresent()) {
            store.save(new Enrichment(offer.id(), hash, Enrichment.Status.DONE, 0, clock.instant(), same.get().model(), 0, null,
                    same.get().facts()));
            return Outcome.REUSED;
        }
        Instant started = clock.instant();
        try {
            OfferFacts facts = prompt.parse(llm.complete(prompt.system(), input, prompt.schema(), prompt.cacheKey()));
            long millis = Duration.between(started, clock.instant()).toMillis();
            store.save(new Enrichment(offer.id(), hash, Enrichment.Status.DONE, 0, clock.instant(), llm.model(), millis, null, facts));
            log.debug("{} read in {} ms: {}", offer.id(), millis, facts);
            lastError = null;
            return Outcome.ASKED_MODEL;
        } catch (LlmClient.LlmUnavailableException e) {
            log.warn("Language model unavailable, next try at the next tick: {}", e.getMessage());
            lastError = e.getMessage();
            return Outcome.UNAVAILABLE;
        } catch (RuntimeException e) {
            int attempts = previous.filter(enrichment -> enrichment.inputHash().equals(hash) && !enrichment.done())
                    .map(Enrichment::attempts).orElse(0) + 1;
            log.warn("{}: reading failed ({} of {}): {}", offer.id(), attempts, properties.maxAttempts(), e.getMessage());
            lastError = e.getMessage();
            store.save(new Enrichment(offer.id(), hash, Enrichment.Status.FAILED, attempts, clock.instant(), llm.model(),
                    Duration.between(started, clock.instant()).toMillis(), e.getMessage(), null));
            return Outcome.ASKED_MODEL;
        }
    }

    private boolean due(Offer offer, @Nullable Enrichment enrichment, Instant now) {
        if (enrichment == null) {
            return true;
        }
        if (!enrichment.inputHash().equals(prompt.hash(prompt.input(offer.listing())))) {
            return true;
        }
        return !enrichment.done() && enrichment.attempts() < properties.maxAttempts()
                && !now.isBefore(enrichment.processedAt().plus(properties.retryAfter()));
    }

    private List<Offer> wanted() {
        return offers.all().stream().filter(offer -> offer.active() && offer.inZone() && offer.areaInRange()).toList();
    }

    private Map<String, Enrichment> byOffer() {
        return store.all().stream().collect(Collectors.toMap(Enrichment::offerId, Function.identity()));
    }

    private void removeOrphans() {
        Set<String> existing = offers.all().stream().map(Offer::id).collect(Collectors.toSet());
        List<String> orphans = store.all().stream().map(Enrichment::offerId).filter(id -> !existing.contains(id)).toList();
        store.delete(orphans);
    }

    private enum Outcome {
        ASKED_MODEL, REUSED, UNAVAILABLE
    }
}
