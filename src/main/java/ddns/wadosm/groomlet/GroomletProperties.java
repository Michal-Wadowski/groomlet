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
                                 Llm llm) {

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
     * The language model that reads offers (redmi-llm: one small model on a phone, ~10 tokens/s, shared with other
     * users). Offers are read one at a time with a pause between, so the model is never flooded.
     *
     * @param baseUrl        OpenAI-compatible base URL ending in /v1
     * @param tick           how often the worker looks for unread offers
     * @param batch          longest the worker reads offers in one go before yielding until the next tick
     * @param pause          pause after each offer, leaving the model to other users
     * @param maxInputChars  the offer text given to the model is cut to this
     * @param maxAttempts    failed readings of one offer before it is left alone (until its text changes)
     * @param retryAfter     wait after a failed reading
     */
    @ConfigurationProperties("llm")
    public record Llm(boolean enabled,
                      String baseUrl,
                      String model,
                      Duration requestTimeout,
                      Duration tick,
                      Duration batch,
                      Duration pause,
                      int maxInputChars,
                      int maxOutputTokens,
                      int maxAttempts,
                      Duration retryAfter) {
    }
}
