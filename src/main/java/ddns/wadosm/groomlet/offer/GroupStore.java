package ddns.wadosm.groomlet.offer;

import java.util.List;
import java.util.Optional;

public interface GroupStore {

    List<OfferGroup> all();

    Optional<OfferGroup> find(String id);

    void save(OfferGroup group);

    void delete(String id);
}
