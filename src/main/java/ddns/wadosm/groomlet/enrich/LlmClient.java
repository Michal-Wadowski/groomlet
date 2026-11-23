package ddns.wadosm.groomlet.enrich;

import java.util.Map;

/**
 * A chat completion constrained to a JSON schema.
 */
public interface LlmClient {

    /**
     * @param cacheKey names the prompt cache of the shared prefix (the system prompt), kept by the server across requests
     * @return the reply's JSON text
     * @throws LlmUnavailableException when the server cannot be reached or is overloaded: try later, not the offer's fault
     */
    String complete(String system, String user, Map<String, Object> schema, String cacheKey);

    String model();

    class LlmUnavailableException extends RuntimeException {

        public LlmUnavailableException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
