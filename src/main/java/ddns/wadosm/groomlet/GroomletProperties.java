package ddns.wadosm.groomlet;

import io.micronaut.context.annotation.ConfigurationProperties;

import java.time.Duration;

/**
 * Static configuration. The search zone (circles and keywords) is in {@code zone.SearchZone}.
 *
 * @param areaMin smallest floor area kept from the portals; the list filter in the app narrows it further
 * @param areaMax largest floor area kept from the portals
 */
@ConfigurationProperties("groomlet")
public record GroomletProperties(double areaMin,
                                 double areaMax,
                                 String userAgent,
                                 Crawl crawl,
                                 Facts facts) {

    /**
     * @param minDelay               shortest pause between two requests to the same portal
     * @param maxDetailsPerSource    offer pages read from one portal in one run, at most
     * @param missedRunsBeforeCheck  runs an offer may be missing from the search results before its page is checked
     * @param maxAge                 offers published longer ago than this are hidden as outdated
     * @param purgeAfter             inactive offers (not favourite, not dismissed) are deleted after this
     */
    @ConfigurationProperties("crawl")
    public record Crawl(Duration interval,
                        Duration jitter,
                        Duration minDelay,
                        Duration maxDelay,
                        Duration requestTimeout,
                        int maxDetailsPerSource,
                        int missedRunsBeforeCheck,
                        Duration maxAge,
                        Duration purgeAfter,
                        int imagesPerOffer) {
    }

    /**
     * Facts read from offer texts by rules ({@code enrich.EnrichmentService}).
     *
     * @param enabled whether the job runs (per environment, like the crawl)
     * @param tick    how often it reads offers that are new or changed
     */
    @ConfigurationProperties("facts")
    public record Facts(boolean enabled, Duration tick) {
    }
}
