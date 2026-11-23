package ddns.wadosm.groomlet.enrich;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface EnrichmentStore {

    List<Enrichment> all();

    Optional<Enrichment> find(String offerId);

    /** A finished reading of the same text (the same ad on another portal). */
    Optional<Enrichment> doneWithHash(String inputHash);

    void save(Enrichment enrichment);

    void delete(Collection<String> offerIds);
}
