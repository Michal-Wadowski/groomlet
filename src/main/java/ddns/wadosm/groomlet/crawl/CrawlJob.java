package ddns.wadosm.groomlet.crawl;

import io.micronaut.context.annotation.Requires;
import io.micronaut.scheduling.annotation.Scheduled;
import jakarta.inject.Singleton;
import lombok.RequiredArgsConstructor;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

/**
 * Checks every tick whether the scheduled run is due. Enabled per environment ("groomlet.schedule.enabled"), so tests
 * and the local copy never crawl on their own.
 */
@Singleton
@RequiredArgsConstructor
@Requires(property = "groomlet.schedule.enabled", value = "true")
public class CrawlJob {

    private final CrawlService crawl;
    private final Clock clock;

    @Scheduled(initialDelay = "${groomlet.schedule.initial-delay}", fixedDelay = "${groomlet.schedule.tick}")
    void tick() {
        Instant now = clock.instant();
        Instant next = crawl.crawlState().nextRunAt();
        if ((next == null || !now.isBefore(next)) && crawl.start(Optional.empty())) {
            crawl.scheduleNext(now);
        }
    }
}
