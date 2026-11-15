package ddns.wadosm.groomlet.offer;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface OfferStore {

    List<Offer> all();

    List<Offer> bySource(String source);

    Optional<Offer> find(String id);

    void save(Offer offer);

    void delete(Collection<String> ids);
}
