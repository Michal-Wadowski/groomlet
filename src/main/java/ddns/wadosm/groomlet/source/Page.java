package ddns.wadosm.groomlet.source;

/**
 * @param finalUrl the address after redirects
 */
public record Page(int status, String body, String finalUrl) {

    private static final int OK_MIN = 200;
    private static final int OK_MAX = 299;
    private static final int NOT_FOUND = 404;
    private static final int GONE = 410;

    public boolean ok() {
        return status >= OK_MIN && status <= OK_MAX;
    }

    public boolean gone() {
        return status == NOT_FOUND || status == GONE;
    }
}
