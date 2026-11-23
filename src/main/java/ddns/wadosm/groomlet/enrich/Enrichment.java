package ddns.wadosm.groomlet.enrich;

import io.micronaut.core.annotation.Nullable;
import io.micronaut.serde.annotation.Serdeable;

import java.time.Instant;

/**
 * The facts read from one offer, stored apart from the offer so the crawl never waits for them.
 *
 * @param inputHash identifies the text and rules it was made from: a changed description or rules make it stale
 * @param attempts  failed attempts (0 on success)
 * @param model     what read it: the rules' version ("rules-1"); older readings name a language model
 * @param millis    how long reading took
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
