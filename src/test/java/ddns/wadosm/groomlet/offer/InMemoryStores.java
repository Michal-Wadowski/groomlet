package ddns.wadosm.groomlet.offer;

import ddns.wadosm.groomlet.enrich.Enrichment;
import ddns.wadosm.groomlet.enrich.EnrichmentStore;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public final class InMemoryStores {

    private InMemoryStores() {
    }

    public static final class Offers implements OfferStore {

        private final Map<String, Offer> offers = new LinkedHashMap<>();

        @Override
        public List<Offer> all() {
            return new ArrayList<>(offers.values());
        }

        @Override
        public List<Offer> bySource(String source) {
            return offers.values().stream().filter(offer -> offer.source().equals(source)).toList();
        }

        @Override
        public Optional<Offer> find(String id) {
            return Optional.ofNullable(offers.get(id));
        }

        @Override
        public void save(Offer offer) {
            offers.put(offer.id(), offer);
        }

        @Override
        public void delete(Collection<String> ids) {
            ids.forEach(offers::remove);
        }
    }

    public static final class Groups implements GroupStore {

        private final Map<String, OfferGroup> groups = new LinkedHashMap<>();

        @Override
        public List<OfferGroup> all() {
            return new ArrayList<>(groups.values());
        }

        @Override
        public Optional<OfferGroup> find(String id) {
            return Optional.ofNullable(groups.get(id));
        }

        @Override
        public void save(OfferGroup group) {
            groups.put(group.id(), group);
        }

        @Override
        public void delete(String id) {
            groups.remove(id);
        }
    }

    public static final class State implements StateStore {

        private final Map<String, Object> values = new LinkedHashMap<>();

        @Override
        public <T> Optional<T> get(String key, Class<T> type) {
            return Optional.ofNullable(values.get(key)).map(type::cast);
        }

        @Override
        public void put(String key, Object value) {
            values.put(key, value);
        }
    }

    public static final class Enrichments implements EnrichmentStore {

        private final Map<String, Enrichment> enrichments = new LinkedHashMap<>();

        @Override
        public List<Enrichment> all() {
            return new ArrayList<>(enrichments.values());
        }

        @Override
        public Optional<Enrichment> find(String offerId) {
            return Optional.ofNullable(enrichments.get(offerId));
        }

        @Override
        public Optional<Enrichment> doneWithHash(String inputHash) {
            return enrichments.values().stream().filter(enrichment -> enrichment.done() && enrichment.inputHash().equals(inputHash)).findFirst();
        }

        @Override
        public void save(Enrichment enrichment) {
            enrichments.put(enrichment.offerId(), enrichment);
        }

        @Override
        public void delete(Collection<String> offerIds) {
            offerIds.forEach(enrichments::remove);
        }
    }
}
