package ddns.wadosm.groomlet.source;

/**
 * The page does not look like the adapter expects: the portal changed its layout.
 */
public class ParseException extends RuntimeException {

    public ParseException(String message) {
        super(message);
    }
}
