package ddns.wadosm.groomlet.offer;

import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoDatabase;
import com.mongodb.client.model.Indexes;
import io.micronaut.context.annotation.Value;
import jakarta.inject.Singleton;
import org.bson.Document;

/**
 * The app's database. No migration tool: indexes are ensured on startup, stored records tolerate missing fields.
 */
@Singleton
public class GroomletDatabase {

    static final String OFFERS = "offers";
    static final String GROUPS = "groups";
    static final String STATE = "state";
    static final String ENRICHMENTS = "enrichments";
    static final String INPUT_HASH_FIELD = "inputHash";
    static final String SOURCE_FIELD = "listing.source";

    private final MongoDatabase database;

    public GroomletDatabase(MongoClient client, @Value("${groomlet.mongodb.database}") String databaseName) {
        this.database = client.getDatabase(databaseName);
        collection(OFFERS).createIndex(Indexes.ascending(SOURCE_FIELD));
        collection(ENRICHMENTS).createIndex(Indexes.ascending(INPUT_HASH_FIELD));
    }

    MongoCollection<Document> collection(String name) {
        return database.getCollection(name);
    }
}
