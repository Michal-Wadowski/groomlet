package ddns.wadosm.groomlet.http;

import ddns.wadosm.groomlet.GroomletProperties;
import ddns.wadosm.groomlet.source.FetchException;
import ddns.wadosm.groomlet.source.Fetcher;
import ddns.wadosm.groomlet.source.Page;
import lombok.extern.slf4j.Slf4j;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.random.RandomGenerator;
import java.util.zip.GZIPInputStream;

/**
 * Reads one portal like a person browsing it: one request at a time, a random pause of a few seconds before each,
 * a browser's headers. Server errors and timeouts are retried twice; 403 and 429 stop the portal's run at once.
 */
@Slf4j
public class PoliteFetcher implements Fetcher {

    private static final int FORBIDDEN = 403;
    private static final int TOO_MANY_REQUESTS = 429;
    private static final int SERVER_ERROR = 500;
    private static final int ATTEMPTS = 3;
    private static final Duration RETRY_BACKOFF = Duration.ofSeconds(10);
    private static final String GZIP = "gzip";

    private final HttpClient client;
    private final GroomletProperties properties;
    private final RandomGenerator random;
    private final AtomicInteger requests = new AtomicInteger();

    public PoliteFetcher(HttpClient client, GroomletProperties properties, RandomGenerator random) {
        this.client = client;
        this.properties = properties;
        this.random = random;
    }

    @Override
    public int requests() {
        return requests.get();
    }

    @Override
    public Page get(String url) {
        for (int attempt = 1; ; attempt++) {
            pause(attempt);
            try {
                requests.incrementAndGet();
                HttpResponse<byte[]> response = client.send(request(url), HttpResponse.BodyHandlers.ofByteArray());
                int status = response.statusCode();
                if (status == FORBIDDEN || status == TOO_MANY_REQUESTS) {
                    throw new FetchException("HTTP " + status + " for " + url + " - portal odmawia, przerwano");
                }
                if (status >= SERVER_ERROR && attempt < ATTEMPTS) {
                    log.info("HTTP {} for {}, retrying", status, url);
                    continue;
                }
                return new Page(status, body(response), response.uri().toString());
            } catch (IOException e) {
                if (attempt >= ATTEMPTS) {
                    throw new FetchException(e.getClass().getSimpleName() + " for " + url, e);
                }
                log.info("{} for {}, retrying", e.getClass().getSimpleName(), url);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new FetchException("Interrupted", e);
            }
        }
    }

    private HttpRequest request(String url) {
        return HttpRequest.newBuilder(URI.create(url))
                .timeout(properties.crawl().requestTimeout())
                .header("User-Agent", properties.userAgent())
                .header("Accept", "text/html,application/xhtml+xml,application/json;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "pl-PL,pl;q=0.9,en;q=0.5")
                .header("Accept-Encoding", GZIP)
                .GET()
                .build();
    }

    private void pause(int attempt) {
        if (requests.get() == 0 && attempt == 1) {
            return;
        }
        long min = properties.crawl().minDelay().toMillis();
        long max = properties.crawl().maxDelay().toMillis();
        long millis = attempt > 1 ? RETRY_BACKOFF.toMillis() * (attempt - 1) : min + random.nextLong(Math.max(1, max - min));
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new FetchException("Interrupted", e);
        }
    }

    private static String body(HttpResponse<byte[]> response) throws IOException {
        boolean gzip = response.headers().firstValue("Content-Encoding").map(GZIP::equalsIgnoreCase).orElse(false);
        byte[] bytes = gzip ? new GZIPInputStream(new ByteArrayInputStream(response.body())).readAllBytes() : response.body();
        return new String(bytes, StandardCharsets.UTF_8);
    }
}
