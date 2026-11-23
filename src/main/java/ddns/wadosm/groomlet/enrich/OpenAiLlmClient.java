package ddns.wadosm.groomlet.enrich;

import ddns.wadosm.groomlet.GroomletProperties;
import jakarta.inject.Singleton;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * The redmi-llm gateway (OpenAI-compatible, llama.cpp behind it). Reasoning is off (LFM3 otherwise thinks for minutes
 * before answering), temperature 0, the reply constrained to the schema by llama.cpp's grammar. The system prompt goes
 * first and byte-identical in every request, with a named prompt cache ({@code X-Cache-Key}): the node keeps its
 * processed prefix across requests, model switches and restarts, so only the offer's own text is processed each time.
 */
@Slf4j
@Singleton
public class OpenAiLlmClient implements LlmClient {

    private static final String CACHE_HEADER = "X-Cache-Key";
    private static final String CACHE_RESULT_HEADER = "x-prompt-cache";
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);
    private static final int CLIENT_ERROR_MIN = 400;
    private static final int SERVER_ERROR_MIN = 500;
    private static final int TOO_MANY_REQUESTS = 429;
    private static final int ERROR_BODY_SHOWN = 300;

    private final GroomletProperties.Llm properties;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build();
    private final JsonMapper json = JsonMapper.builder().build();

    public OpenAiLlmClient(GroomletProperties properties) {
        this.properties = properties.llm();
    }

    @Override
    public String model() {
        return properties.model();
    }

    @Override
    public String complete(String system, String user, Map<String, Object> schema, String cacheKey) {
        Map<String, Object> body = Map.of(
                "model", properties.model(),
                "temperature", 0,
                "max_tokens", properties.maxOutputTokens(),
                "reasoning_effort", "none",
                "messages", List.of(Map.of("role", "system", "content", system), Map.of("role", "user", "content", user)),
                "response_format", Map.of("type", "json_schema", "json_schema", Map.of("name", "facts", "strict", true, "schema", schema)));
        HttpRequest request = HttpRequest.newBuilder(URI.create(properties.baseUrl() + "/chat/completions"))
                .timeout(properties.requestTimeout())
                .header("Content-Type", "application/json")
                .header(CACHE_HEADER, cacheKey)
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)))
                .build();
        HttpResponse<String> response;
        try {
            response = http.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new LlmUnavailableException("LLM unreachable: " + e, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new LlmUnavailableException("Interrupted", e);
        }
        if (response.statusCode() >= SERVER_ERROR_MIN || response.statusCode() == TOO_MANY_REQUESTS) {
            throw new LlmUnavailableException("LLM answered HTTP %d: %s".formatted(response.statusCode(), abbreviate(response.body())), null);
        }
        if (response.statusCode() >= CLIENT_ERROR_MIN) {
            throw new IllegalStateException("LLM refused the request, HTTP %d: %s".formatted(response.statusCode(), abbreviate(response.body())));
        }
        JsonNode reply = json.readTree(response.body());
        JsonNode choice = reply.path("choices").path(0);
        log.debug("LLM: {} prompt tokens ({} cached, cache {}), {} answer tokens, finish {}",
                reply.path("usage").path("prompt_tokens").asInt(), reply.path("usage").path("prompt_tokens_details").path("cached_tokens").asInt(),
                response.headers().firstValue(CACHE_RESULT_HEADER).orElse("-"), reply.path("usage").path("completion_tokens").asInt(),
                choice.path("finish_reason").asString());
        String content = choice.path("message").path("content").asString("");
        if (content.isBlank()) {
            throw new IllegalStateException("LLM gave no answer (finish reason %s)".formatted(choice.path("finish_reason").asString()));
        }
        return content;
    }

    private static String abbreviate(String text) {
        return text.length() <= ERROR_BODY_SHOWN ? text : text.substring(0, ERROR_BODY_SHOWN) + "…";
    }
}
