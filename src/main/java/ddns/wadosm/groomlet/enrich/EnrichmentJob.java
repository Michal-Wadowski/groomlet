package ddns.wadosm.groomlet.enrich;

import io.micronaut.context.annotation.Requires;
import io.micronaut.scheduling.annotation.Scheduled;
import jakarta.inject.Singleton;
import lombok.RequiredArgsConstructor;

/**
 * Reads unread offers every tick. Enabled per environment ("groomlet.llm.enabled"), so tests and the local copy never
 * use the model on their own.
 */
@Singleton
@RequiredArgsConstructor
@Requires(property = "groomlet.llm.enabled", value = "true")
public class EnrichmentJob {

    private final EnrichmentService enrichment;

    @Scheduled(initialDelay = "${groomlet.schedule.initial-delay}", fixedDelay = "${groomlet.llm.tick}")
    void tick() {
        enrichment.runBatch();
    }
}
