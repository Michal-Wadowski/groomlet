package ddns.wadosm.groomlet.source;

import java.util.List;

/**
 * One portal: how to search it for commercial rentals in Mokotów, Ursynów and the whole of Warsaw, and how to read a
 * single offer.
 */
public interface SourceAdapter {

    /** Short stable id, part of every stored offer id. */
    String id();

    String label();

    /**
     * The searches this portal is read with, in order: an offer found by several keeps the first one's scope.
     */
    default List<SearchScope> scopes() {
        return List.of(SearchScope.values());
    }

    /**
     * Reads all result pages of one search. The result may still contain offers outside the area range or the zone
     * when the portal cannot filter by them; the crawl filters again.
     */
    List<Listing> search(Fetcher fetcher, SearchScope scope);

    /**
     * Reads the offer's own page: completes a listing from the search, or checks whether it still exists.
     */
    DetailResult detail(Fetcher fetcher, Listing listing);

    /**
     * True when the search returns every matching offer, complete: an offer missing from it has ended, and its page
     * is never read to check.
     */
    default boolean searchListsEverything() {
        return false;
    }
}
