package ddns.wadosm.groomlet.enrich;

import jakarta.inject.Singleton;

import java.time.Duration;

@Singleton
class ThreadSleeper implements Sleeper {

    @Override
    public void sleep(Duration duration) throws InterruptedException {
        Thread.sleep(duration);
    }
}
