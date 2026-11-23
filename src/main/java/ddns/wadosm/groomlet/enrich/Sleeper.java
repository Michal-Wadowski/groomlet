package ddns.wadosm.groomlet.enrich;

import java.time.Duration;

/**
 * Waits between requests to the language model (replaced in tests).
 */
@FunctionalInterface
public interface Sleeper {

    void sleep(Duration duration) throws InterruptedException;
}
