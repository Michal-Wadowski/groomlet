package ddns.wadosm.groomlet.http;

import ddns.wadosm.groomlet.GroomletProperties;
import ddns.wadosm.groomlet.source.Fetcher;
import jakarta.inject.Singleton;

import java.net.http.HttpClient;
import java.util.random.RandomGenerator;

/**
 * A fresh fetcher (own pace, own request count) for each portal of a run.
 */
@Singleton
public class FetcherFactory {

    private final HttpClient client;
    private final GroomletProperties properties;
    private final RandomGenerator random;

    public FetcherFactory(GroomletProperties properties, RandomGenerator random) {
        this.properties = properties;
        this.random = random;
        this.client = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(properties.crawl().requestTimeout())
                .build();
    }

    public Fetcher create() {
        return new PoliteFetcher(client, properties, random);
    }
}
