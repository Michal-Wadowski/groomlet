package ddns.wadosm.groomlet.offer;

import java.util.Optional;

/**
 * Small documents by key: crawl state, per-source results.
 */
public interface StateStore {

    <T> Optional<T> get(String key, Class<T> type);

    void put(String key, Object value);
}
