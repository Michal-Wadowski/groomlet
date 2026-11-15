package ddns.wadosm.groomlet;

import io.micronaut.context.annotation.Factory;
import jakarta.inject.Singleton;

import java.time.Clock;
import java.util.random.RandomGenerator;

@Factory
class ClockFactory {

    @Singleton
    Clock clock() {
        return Clock.systemDefaultZone();
    }

    // Request delays and schedule jitter; a bean so tests can make them deterministic
    @Singleton
    RandomGenerator random() {
        return RandomGenerator.getDefault();
    }
}
