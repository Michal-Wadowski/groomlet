package ddns.wadosm.groomlet.enrich;

import io.micronaut.core.annotation.Nullable;
import io.micronaut.serde.annotation.Serdeable;

import java.time.Instant;

/**
 * The language model's reading of one offer, stored apart from the offer so the crawl never waits for it.
 *
 * @param inputHash identifies the text and prompt it was made from: a changed description or prompt makes it stale
 * @param attempts  failed attempts in a row (reset by success)
 * @param millis    how long the model took
 */
@Serdeable
public record Enrichment(String offerId,
                         String inputHash,
                         Status status,
                         int attempts,
                         Instant processedAt,
                         @Nullable String model,
                         long millis,
                         @Nullable String error,
                         @Nullable OfferFacts facts) {

    public enum Status {
        DONE, FAILED
    }

    public boolean done() {
        return status == Status.DONE;
    }
}
