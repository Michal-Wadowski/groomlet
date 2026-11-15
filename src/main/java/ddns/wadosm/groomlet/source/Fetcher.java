package ddns.wadosm.groomlet.source;

/**
 * Reads pages of one portal. Implementations keep the pace polite; adapters only say what to read.
 */
public interface Fetcher {

    /**
     * @throws FetchException on a network error, a server error after retries, or when the portal refuses (403, 429)
     */
    Page get(String url);

    /** Requests made so far, for the status page. */
    default int requests() {
        return 0;
    }
}
