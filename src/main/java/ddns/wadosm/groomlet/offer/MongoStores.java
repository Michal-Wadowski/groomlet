package ddns.wadosm.groomlet.offer;

import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.ReplaceOptions;
import ddns.wadosm.groomlet.enrich.Enrichment;
import ddns.wadosm.groomlet.enrich.EnrichmentStore;
import jakarta.inject.Singleton;
import org.bson.Document;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

final class MongoStores {

    private static final String ID = "_id";
    private static final ReplaceOptions UPSERT = new ReplaceOptions().upsert(true);

    private MongoStores() {
    }

    @Singleton
    static class MongoOfferStore implements OfferStore {

        private final MongoCollection<Document> collection;
        private final JsonCodec codec;

        MongoOfferStore(GroomletDatabase database, JsonCodec codec) {
            this.collection = database.collection(GroomletDatabase.OFFERS);
            this.codec = codec;
        }

        @Override
        public List<Offer> all() {
            return collection.find().map(document -> codec.read(document, Offer.class)).into(new ArrayList<>());
        }

        @Override
        public List<Offer> bySource(String source) {
            return collection.find(Filters.eq(GroomletDatabase.SOURCE_FIELD, source))
                    .map(document -> codec.read(document, Offer.class)).into(new ArrayList<>());
        }

        @Override
        public Optional<Offer> find(String id) {
            return Optional.ofNullable(collection.find(Filters.eq(ID, id)).first()).map(document -> codec.read(document, Offer.class));
        }

        @Override
        public void save(Offer offer) {
            collection.replaceOne(Filters.eq(ID, offer.id()), codec.document(offer.id(), offer), UPSERT);
        }

        @Override
        public void delete(Collection<String> ids) {
            if (!ids.isEmpty()) {
                collection.deleteMany(Filters.in(ID, ids));
            }
        }
    }

    @Singleton
    static class MongoGroupStore implements GroupStore {

        private final MongoCollection<Document> collection;
        private final JsonCodec codec;

        MongoGroupStore(GroomletDatabase database, JsonCodec codec) {
            this.collection = database.collection(GroomletDatabase.GROUPS);
            this.codec = codec;
        }

        @Override
        public List<OfferGroup> all() {
            return collection.find().map(document -> codec.read(document, OfferGroup.class)).into(new ArrayList<>());
        }

        @Override
        public Optional<OfferGroup> find(String id) {
            return Optional.ofNullable(collection.find(Filters.eq(ID, id)).first()).map(document -> codec.read(document, OfferGroup.class));
        }

        @Override
        public void save(OfferGroup group) {
            collection.replaceOne(Filters.eq(ID, group.id()), codec.document(group.id(), group), UPSERT);
        }

        @Override
        public void delete(String id) {
            collection.deleteOne(Filters.eq(ID, id));
        }
    }

    @Singleton
    static class MongoEnrichmentStore implements EnrichmentStore {

        private static final String STATUS = "status";

        private final MongoCollection<Document> collection;
        private final JsonCodec codec;

        MongoEnrichmentStore(GroomletDatabase database, JsonCodec codec) {
            this.collection = database.collection(GroomletDatabase.ENRICHMENTS);
            this.codec = codec;
        }

        @Override
        public List<Enrichment> all() {
            return collection.find().map(document -> codec.read(document, Enrichment.class)).into(new ArrayList<>());
        }

        @Override
        public Optional<Enrichment> find(String offerId) {
            return Optional.ofNullable(collection.find(Filters.eq(ID, offerId)).first()).map(document -> codec.read(document, Enrichment.class));
        }

        @Override
        public Optional<Enrichment> doneWithHash(String inputHash) {
            return Optional.ofNullable(collection.find(Filters.and(Filters.eq(GroomletDatabase.INPUT_HASH_FIELD, inputHash),
                    Filters.eq(STATUS, Enrichment.Status.DONE.name()))).first()).map(document -> codec.read(document, Enrichment.class));
        }

        @Override
        public void save(Enrichment enrichment) {
            collection.replaceOne(Filters.eq(ID, enrichment.offerId()), codec.document(enrichment.offerId(), enrichment), UPSERT);
        }

        @Override
        public void delete(Collection<String> offerIds) {
            if (!offerIds.isEmpty()) {
                collection.deleteMany(Filters.in(ID, offerIds));
            }
        }
    }

    @Singleton
    static class MongoStateStore implements StateStore {

        private static final String DATA = "data";

        private final MongoCollection<Document> collection;
        private final JsonCodec codec;

        MongoStateStore(GroomletDatabase database, JsonCodec codec) {
            this.collection = database.collection(GroomletDatabase.STATE);
            this.codec = codec;
        }

        @Override
        public <T> Optional<T> get(String key, Class<T> type) {
            return Optional.ofNullable(collection.find(Filters.eq(ID, key)).first())
                    .map(document -> codec.read(document.get(DATA, Document.class), type));
        }

        @Override
        public void put(String key, Object value) {
            collection.replaceOne(Filters.eq(ID, key), new Document(ID, key).append(DATA, codec.document(value)), UPSERT);
        }
    }
}
