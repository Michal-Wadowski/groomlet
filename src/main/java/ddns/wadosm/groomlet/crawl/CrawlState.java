package ddns.wadosm.groomlet.crawl;

import io.micronaut.core.annotation.Nullable;
import io.micronaut.serde.annotation.Serdeable;

import java.time.Instant;

@Serdeable
public record CrawlState(@Nullable Instant lastRunAt, @Nullable Instant nextRunAt) {

    static final CrawlState EMPTY = new CrawlState(null, null);
}
