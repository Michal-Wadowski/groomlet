package ddns.wadosm.groomlet.crawl;

import io.micronaut.core.annotation.Nullable;
import io.micronaut.serde.annotation.Serdeable;

import java.time.Instant;

/**
 * The outcome of one portal in one run, kept for the status page.
 *
 * @param listed  offers in the portal's search results
 * @param added   offers seen for the first time
 * @param inZone  of the listed, how many are in the zone and the area range
 * @param ended   offers found ended or removed in this run
 * @param skipped offers whose page could not be read or understood
 * @param elsewhere offers of the whole-Warsaw search whose result already shows another district (page not read)
 */
@Serdeable
public record SourceRun(String source,
                        Instant startedAt,
                        Instant finishedAt,
                        boolean ok,
                        @Nullable String error,
                        int listed,
                        int added,
                        int inZone,
                        int ended,
                        int skipped,
                        int requests,
                        int elsewhere,
                        @Nullable Instant lastSuccessAt) {
}
