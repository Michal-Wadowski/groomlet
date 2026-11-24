package ddns.wadosm.groomlet.crawl;

import ddns.wadosm.groomlet.GroomletProperties;
import ddns.wadosm.groomlet.group.GroupService;
import ddns.wadosm.groomlet.http.FetcherFactory;
import ddns.wadosm.groomlet.image.ImageFingerprints;
import ddns.wadosm.groomlet.location.Location;
import ddns.wadosm.groomlet.offer.Offer;
import ddns.wadosm.groomlet.offer.OfferStore;
import ddns.wadosm.groomlet.offer.StateStore;
import ddns.wadosm.groomlet.source.DetailResult;
import ddns.wadosm.groomlet.source.FetchException;
import ddns.wadosm.groomlet.source.Fetcher;
import ddns.wadosm.groomlet.source.Listing;
import ddns.wadosm.groomlet.source.OfferKind;
import ddns.wadosm.groomlet.source.ParseException;
import ddns.wadosm.groomlet.source.SourceAdapter;
import ddns.wadosm.groomlet.source.SearchScope;
import ddns.wadosm.groomlet.zone.Placement;
import ddns.wadosm.groomlet.zone.ZoneClassifier;
import jakarta.inject.Singleton;
import lombok.extern.slf4j.Slf4j;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import java.util.random.RandomGenerator;
import java.util.stream.Collectors;

/**
 * One run over the portals. Portals run in parallel (different hosts), each one politely sequential:
 * <ol>
 *     <li>read the search results; an error there stops only this portal and marks nothing as ended;</li>
 *     <li>read the page of each new offer (and of changed ones, when the results lack details), filter by area and
 *     zone, fingerprint the photos, group with the same place on other portals;</li>
 *     <li>offers missing from the results for a few runs get their page checked: gone means ended.</li>
 * </ol>
 * Then offers older than the maximum age are ended, and long-ended ones deleted.
 */
@Slf4j
@Singleton
public class CrawlService {

    static final String STATE_KEY = "crawl";
    static final String SOURCE_KEY_PREFIX = "source:";
    private static final String TOO_OLD = "starsze niż %d dni";
    private static final String NOTICE_EXPIRED = "koniec publikacji";
    private static final String OUT_OF_RANGE = "metraż %s m² poza zakresem";
    private static final String NO_AREA = "brak metrażu";
    private static final String NOT_LISTED = "zniknęło z wyników wyszukiwania";

    private final List<SourceAdapter> adapters;
    private final OfferStore offers;
    private final StateStore state;
    private final GroupService groups;
    private final ZoneClassifier zone;
    private final ImageFingerprints fingerprints;
    private final FetcherFactory fetchers;
    private final GroomletProperties properties;
    private final Clock clock;
    private final RandomGenerator random;
    private final AtomicBoolean running = new AtomicBoolean();
    private final ExecutorService background = Executors.newSingleThreadExecutor(Thread.ofVirtual().name("crawl").factory());

    public CrawlService(List<SourceAdapter> adapters, OfferStore offers, StateStore state, GroupService groups, ZoneClassifier zone,
                        ImageFingerprints fingerprints, FetcherFactory fetchers, GroomletProperties properties, Clock clock,
                        RandomGenerator random) {
        this.adapters = adapters;
        this.offers = offers;
        this.state = state;
        this.groups = groups;
        this.zone = zone;
        this.fingerprints = fingerprints;
        this.fetchers = fetchers;
        this.properties = properties;
        this.clock = clock;
        this.random = random;
    }

    public List<SourceAdapter> adapters() {
        return adapters;
    }

    public boolean running() {
        return running.get();
    }

    /**
     * Starts a run in the background.
     *
     * @param only a portal id to run alone, empty for all
     * @return false when a run is already in progress
     */
    public boolean start(Optional<String> only) {
        if (!running.compareAndSet(false, true)) {
            return false;
        }
        background.submit(() -> {
            try {
                runNow(only);
            } catch (RuntimeException e) {
                log.error("Crawl failed", e);
            } finally {
                running.set(false);
            }
        });
        return true;
    }

    /**
     * Runs synchronously; the caller ensures no other run is in progress.
     */
    List<SourceRun> runNow(Optional<String> only) {
        Instant started = clock.instant();
        List<SourceAdapter> selected = adapters.stream().filter(adapter -> only.map(adapter.id()::equals).orElse(true)).toList();
        log.info("Crawl of {} started", selected.stream().map(SourceAdapter::id).toList());
        List<SourceRun> runs;
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<SourceRun>> futures = selected.stream().map(adapter -> executor.submit(() -> crawlSource(adapter))).toList();
            runs = futures.stream().map(CrawlService::await).toList();
        }
        expireAndPurge();
        state.put(STATE_KEY, new CrawlState(started, nextRun(started)));
        log.info("Crawl finished in {} s", Duration.between(started, clock.instant()).toSeconds());
        return runs;
    }

    /**
     * Reads these offers' pages again now, whatever is stored (after an adapter fix); not while a run is in progress.
     *
     * @return the number of offers read, empty when a run is in progress
     */
    public Optional<Integer> refresh(List<Offer> stored) {
        if (!running.compareAndSet(false, true)) {
            return Optional.empty();
        }
        try {
            Fetcher fetcher = fetchers.create();
            Counters counters = new Counters();
            Instant now = clock.instant();
            int read = 0;
            for (Offer offer : stored) {
                Optional<SourceAdapter> adapter = adapters.stream().filter(candidate -> candidate.id().equals(offer.source())).findFirst();
                if (adapter.isEmpty()) {
                    continue;
                }
                DetailResult result = adapter.get().detail(fetcher, offer.listing());
                if (result instanceof DetailResult.Found found) {
                    Listing listing = found.listing().scope() == null ? found.listing().withScope(offer.listing().scope()) : found.listing();
                    save(listing, Optional.of(offer), now, counters);
                } else if (result instanceof DetailResult.Gone gone && offer.active()) {
                    offers.save(offer.deactivated(gone.reason(), now));
                }
                read++;
            }
            log.info("Read {} offer pages again", read);
            return Optional.of(read);
        } finally {
            running.set(false);
        }
    }

    public CrawlState crawlState() {
        return state.get(STATE_KEY, CrawlState.class).orElse(CrawlState.EMPTY);
    }

    public Optional<SourceRun> lastRun(String source) {
        return state.get(SOURCE_KEY_PREFIX + source, SourceRun.class);
    }

    /**
     * Postpones the next scheduled run (first start: the first run is due at once).
     */
    public void scheduleNext(Instant from) {
        state.put(STATE_KEY, new CrawlState(crawlState().lastRunAt(), nextRun(from)));
    }

    private Instant nextRun(Instant from) {
        long jitter = properties.crawl().jitter().toSeconds();
        long offset = jitter == 0 ? 0 : random.nextLong(-jitter, jitter + 1);
        return from.plus(properties.crawl().interval()).plusSeconds(offset);
    }

    SourceRun crawlSource(SourceAdapter adapter) {
        Instant started = clock.instant();
        Fetcher fetcher = fetchers.create();
        Counters counters = new Counters();
        Optional<Instant> previousSuccess = lastRun(adapter.id()).map(SourceRun::lastSuccessAt);
        SourceRun run;
        try {
            // Pages of a search may overlap (promoted offers, re-sorting between pages), and the whole-Warsaw search repeats
            // the district ones: an offer keeps the scope of the first search that found it
            Map<String, Listing> found = new LinkedHashMap<>();
            for (SearchScope scope : adapter.scopes()) {
                adapter.search(fetcher, scope).forEach(listing -> found.putIfAbsent(listing.id(),
                        listing.scope() == null ? listing.withScope(scope) : listing));
            }
            List<Listing> listed = List.copyOf(found.values());
            counters.listed = listed.size();
            Map<String, Offer> stored = offers.bySource(adapter.id()).stream().collect(Collectors.toMap(Offer::id, Function.identity()));
            for (Listing listing : listed) {
                process(adapter, fetcher, listing, Optional.ofNullable(stored.get(listing.id())), counters);
            }
            Set<String> seen = listed.stream().map(Listing::id).collect(Collectors.toSet());
            stored.values().stream()
                    .filter(offer -> offer.active() && !seen.contains(offer.id()))
                    .forEach(offer -> checkMissing(adapter, fetcher, offer, counters));
            run = new SourceRun(adapter.id(), started, clock.instant(), true, null, counters.listed, counters.added, counters.inZone,
                    counters.ended, counters.skipped, fetcher.requests(), counters.elsewhere, clock.instant());
        } catch (FetchException | ParseException e) {
            log.warn("{}: {}", adapter.id(), e.getMessage());
            run = failed(adapter, started, e.getMessage(), counters, fetcher, previousSuccess);
        } catch (RuntimeException e) {
            log.error("{} failed", adapter.id(), e);
            run = failed(adapter, started, e.getClass().getSimpleName() + ": " + e.getMessage(), counters, fetcher, previousSuccess);
        }
        state.put(SOURCE_KEY_PREFIX + adapter.id(), run);
        log.info("{}: {}", adapter.id(), run);
        return run;
    }

    private SourceRun failed(SourceAdapter adapter, Instant started, String error, Counters counters, Fetcher fetcher, Optional<Instant> lastSuccess) {
        return new SourceRun(adapter.id(), started, clock.instant(), false, error, counters.listed, counters.added, counters.inZone,
                counters.ended, counters.skipped, fetcher.requests(), counters.elsewhere, lastSuccess.orElse(null));
    }

    private void process(SourceAdapter adapter, Fetcher fetcher, Listing listing, Optional<Offer> existing, Counters counters) {
        Instant now = clock.instant();
        if (!listing.active()) {
            existing.filter(Offer::active).ifPresent(offer -> {
                offers.save(offer.deactivated("zakończone na portalu", now));
                counters.ended++;
            });
            return;
        }
        if (existing.isEmpty() && listing.area() != null && !inRange(listing.area())) {
            return;
        }
        // Not stored, like out-of-range offers: the whole-Warsaw search lists hundreds of these every run
        if (existing.isEmpty() && listing.scope() == SearchScope.WARSAW && zone.clearlyElsewhere(listing)) {
            counters.elsewhere++;
            return;
        }
        Listing full = listing;
        if (needsDetail(listing, existing)) {
            if (counters.details >= properties.crawl().maxDetailsPerSource()) {
                counters.skipped++;
                return;
            }
            counters.details++;
            DetailResult result;
            try {
                result = adapter.detail(fetcher, listing);
            } catch (ParseException e) {
                log.warn("{}: {} ({})", adapter.id(), e.getMessage(), listing.url());
                counters.skipped++;
                return;
            }
            if (result instanceof DetailResult.Gone gone) {
                existing.filter(Offer::active).ifPresent(offer -> {
                    offers.save(offer.deactivated(gone.reason(), now));
                    counters.ended++;
                });
                return;
            }
            Listing detailed = ((DetailResult.Found) result).listing();
            full = detailed.scope() == null ? detailed.withScope(listing.scope()) : detailed;
        } else if (existing.isPresent() && !listing.complete()) {
            full = refreshed(existing.get().listing(), listing);
        }
        save(full, existing, now, counters);
    }

    private boolean needsDetail(Listing listing, Optional<Offer> existing) {
        if (listing.complete()) {
            return false;
        }
        // No photos: the portal may have added some, or an older version of the adapter missed them (szybko, Otodom)
        return existing.map(offer -> !offer.listing().complete() || !Objects.equals(offer.listing().price(), listing.price())
                        || offer.listing().imageList().isEmpty())
                .orElse(true);
    }

    /**
     * Stored details with the values the search results show now.
     */
    private static Listing refreshed(Listing stored, Listing listed) {
        return stored.toBuilder()
                .scope(stored.scope() != null ? stored.scope() : listed.scope())
                .price(listed.price() != null ? listed.price() : stored.price())
                .area(stored.area() != null ? stored.area() : listed.area())
                .active(true)
                .build();
    }

    private void save(Listing listing, Optional<Offer> existing, Instant now, Counters counters) {
        boolean areaInRange = listing.kindOrDefault() == OfferKind.NOTICE || listing.area() != null && inRange(listing.area());
        Placement match = areaInRange ? zone.evaluate(listing) : new Placement(false, listing.area() == null ? NO_AREA
                : OUT_OF_RANGE.formatted(listing.area()), false, Location.UNKNOWN);
        List<Long> hashes = existing.filter(offer -> offer.listing().imageList().equals(listing.imageList()) && !offer.hashes().isEmpty())
                .map(Offer::hashes)
                .orElseGet(() -> match.inZone() ? fingerprints.of(listing.imageList()) : List.of());
        Offer offer = existing.map(Offer::toBuilder).orElseGet(() -> Offer.builder().id(listing.id()).firstSeenAt(now))
                .listing(listing)
                .lastSeenAt(now)
                .active(true)
                .inactiveReason(null)
                .inactiveAt(null)
                .missedRuns(0)
                .areaInRange(areaInRange)
                .inZone(match.inZone())
                .zoneReason(match.reason())
                .core(match.core())
                .location(match.location())
                .imageHashes(hashes)
                .build();
        offers.save(offer);
        if (existing.isEmpty()) {
            counters.added++;
        }
        if (match.inZone()) {
            counters.inZone++;
        }
        if (areaInRange && offer.groupId() == null) {
            groups.assign(offer);
        }
    }

    private void checkMissing(SourceAdapter adapter, Fetcher fetcher, Offer offer, Counters counters) {
        int missed = offer.missedRuns() + 1;
        // Out of the range: not worth a request; the whole-Warsaw results are read only a few pages deep anyway
        boolean notWorthChecking = adapter.searchListsEverything() || !offer.inZone() || !offer.areaInRange();
        if (notWorthChecking && missed >= properties.crawl().missedRunsBeforeCheck()) {
            offers.save(offer.deactivated(NOT_LISTED, clock.instant()).withMissedRuns(missed));
            counters.ended++;
            return;
        }
        if (missed < properties.crawl().missedRunsBeforeCheck() || counters.details >= properties.crawl().maxDetailsPerSource()) {
            offers.save(offer.withMissedRuns(missed));
            return;
        }
        counters.details++;
        try {
            if (adapter.detail(fetcher, offer.listing()) instanceof DetailResult.Gone gone) {
                offers.save(offer.deactivated(gone.reason(), clock.instant()).withMissedRuns(missed));
                counters.ended++;
            } else {
                // Still there, only not in the results (beyond the pages read, or re-sorted): check again later
                offers.save(offer.withMissedRuns(0));
            }
        } catch (ParseException e) {
            offers.save(offer.withMissedRuns(missed));
            counters.skipped++;
        }
    }

    private void expireAndPurge() {
        Instant now = clock.instant();
        Instant oldest = now.minus(properties.crawl().maxAge());
        Instant purgeBefore = now.minus(properties.crawl().purgeAfter());
        GroupService.Snapshot snapshot = groups.snapshot();
        Set<String> kept = snapshot.groups().stream().filter(group -> group.keep())
                .flatMap(group -> group.offerIds().stream()).collect(Collectors.toSet());
        for (Offer offer : snapshot.offers().values()) {
            if (offer.active() && offer.listing().expiresAt() != null && offer.listing().expiresAt().isBefore(now)) {
                offers.save(offer.deactivated(NOTICE_EXPIRED, now));
            } else if (offer.active() && offer.publishedAt().isBefore(oldest)) {
                offers.save(offer.deactivated(TOO_OLD.formatted(properties.crawl().maxAge().toDays()), now));
            }
        }
        List<Offer> purged = snapshot.offers().values().stream()
                .filter(offer -> !offer.active() && offer.inactiveAt() != null && offer.inactiveAt().isBefore(purgeBefore))
                .filter(offer -> !kept.contains(offer.id()))
                .toList();
        if (!purged.isEmpty()) {
            log.info("Deleting {} offers ended before {}", purged.size(), purgeBefore);
            groups.removeOffers(purged);
        }
    }

    private boolean inRange(double area) {
        return area >= properties.areaMin() && area <= properties.areaMax();
    }

    private static SourceRun await(Future<SourceRun> future) {
        try {
            return future.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted", e);
        } catch (ExecutionException e) {
            throw new IllegalStateException(e.getCause());
        }
    }

    private static final class Counters {
        int listed;
        int added;
        int inZone;
        int ended;
        int skipped;
        int details;
        int elsewhere;
    }
}
