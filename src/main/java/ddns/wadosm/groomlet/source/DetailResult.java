package ddns.wadosm.groomlet.source;

public sealed interface DetailResult {

    record Found(Listing listing) implements DetailResult {
    }

    /**
     * The offer no longer exists or the portal marks it as ended.
     */
    record Gone(String reason) implements DetailResult {
    }
}
