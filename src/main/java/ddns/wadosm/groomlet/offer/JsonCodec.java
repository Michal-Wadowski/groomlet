package ddns.wadosm.groomlet.offer;

import io.micronaut.serde.ObjectMapper;
import jakarta.inject.Singleton;
import lombok.RequiredArgsConstructor;
import org.bson.Document;
import org.bson.json.JsonMode;
import org.bson.json.JsonWriterSettings;

import java.io.IOException;
import java.io.UncheckedIOException;

/**
 * The single place where stored records are converted to and from Mongo documents (through JSON).
 */
@Singleton
@RequiredArgsConstructor
public class JsonCodec {

    private static final JsonWriterSettings PLAIN_JSON = JsonWriterSettings.builder().outputMode(JsonMode.RELAXED).build();
    private static final String MONGO_ID = "_id";

    private final ObjectMapper objectMapper;

    public Document document(String id, Object value) {
        try {
            return Document.parse(objectMapper.writeValueAsString(value)).append(MONGO_ID, id);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot serialize " + value.getClass().getSimpleName(), e);
        }
    }

    public Document document(Object value) {
        try {
            return Document.parse(objectMapper.writeValueAsString(value));
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot serialize " + value.getClass().getSimpleName(), e);
        }
    }

    public <T> T read(Document document, Class<T> type) {
        Document copy = new Document(document);
        copy.remove(MONGO_ID);
        try {
            return objectMapper.readValue(copy.toJson(PLAIN_JSON), type);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read stored " + type.getSimpleName(), e);
        }
    }
}
