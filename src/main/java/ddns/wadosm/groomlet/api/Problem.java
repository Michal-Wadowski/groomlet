package ddns.wadosm.groomlet.api;

import io.micronaut.serde.annotation.Serdeable;

/**
 * Body of a 4xx answer, the message in Polish for the app to show as it is.
 */
@Serdeable
public record Problem(String message) {
}
