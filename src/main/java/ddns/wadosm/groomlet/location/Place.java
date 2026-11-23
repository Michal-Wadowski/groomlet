package ddns.wadosm.groomlet.location;

import io.micronaut.core.annotation.Nullable;

/**
 * A district, optionally narrowed to one of its MSI quarters.
 */
public record Place(String district, @Nullable String quarter) {
}
