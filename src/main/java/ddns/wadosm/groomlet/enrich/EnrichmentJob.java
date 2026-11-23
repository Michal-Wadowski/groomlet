package ddns.wadosm.groomlet.enrich;

import io.micronaut.context.annotation.Requires;
import io.micronaut.scheduling.annotation.Scheduled;
import jakarta.inject.Singleton;
import lombok.RequiredArgsConstructor;

/**
 * Reads the facts of new and changed offers every tick. Enabled per environment ("groomlet.facts.enabled").
 */
@Singleton
@RequiredArgsConstructor
@Requires(property = "groomlet.facts.enabled", value = "true")
public class EnrichmentJob {

    private final EnrichmentService enrichment;

    @Scheduled(initialDelay = "${groomlet.schedule.initial-delay}", fixedDelay = "${groomlet.facts.tick}")
    void tick() {
        enrichment.runBatch();
    }
}
