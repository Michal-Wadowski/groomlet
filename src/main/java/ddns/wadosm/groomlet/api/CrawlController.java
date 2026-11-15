package ddns.wadosm.groomlet.api;

import ddns.wadosm.groomlet.crawl.CrawlService;
import ddns.wadosm.groomlet.crawl.CrawlState;
import ddns.wadosm.groomlet.crawl.SourceRun;
import ddns.wadosm.groomlet.group.GroupService;
import ddns.wadosm.groomlet.zone.SearchZone;
import ddns.wadosm.groomlet.zone.ZoneArea;
import io.micronaut.core.annotation.Nullable;
import io.micronaut.http.HttpResponse;
import io.micronaut.http.HttpStatus;
import io.micronaut.http.annotation.Controller;
import io.micronaut.http.annotation.Get;
import io.micronaut.http.annotation.Post;
import io.micronaut.http.annotation.QueryValue;
import io.micronaut.serde.annotation.Serdeable;
import lombok.RequiredArgsConstructor;

import java.util.List;
import java.util.Optional;

@Controller("/api")
@RequiredArgsConstructor
public class CrawlController {

    private static final String ALREADY_RUNNING = "Wyszukiwanie już trwa.";

    private final CrawlService crawl;
    private final GroupService groups;
    private final SearchZone zone;

    @Serdeable
    public record RegroupResult(int groups) {
    }

    @Serdeable
    public record SourceStatus(String id, String label, @Nullable SourceRun lastRun) {
    }

    @Serdeable
    public record Status(boolean running, CrawlState state, List<SourceStatus> sources, String zone, List<ZoneArea> areas) {
    }

    @Get("/status")
    public Status status() {
        List<SourceStatus> sources = crawl.adapters().stream()
                .map(adapter -> new SourceStatus(adapter.id(), adapter.label(), crawl.lastRun(adapter.id()).orElse(null)))
                .toList();
        return new Status(crawl.running(), crawl.crawlState(), sources, zone.describe(), zone.areas());
    }

    @Post("/regroup")
    public HttpResponse<?> regroup() {
        if (crawl.running()) {
            return HttpResponse.status(HttpStatus.CONFLICT).body(new Problem(ALREADY_RUNNING));
        }
        return HttpResponse.ok(new RegroupResult(groups.regroup()));
    }

    @Post("/crawl")
    public HttpResponse<?> start(@Nullable @QueryValue String source) {
        return crawl.start(Optional.ofNullable(source).filter(value -> !value.isBlank()))
                ? HttpResponse.accepted()
                : HttpResponse.status(HttpStatus.CONFLICT).body(new Problem(ALREADY_RUNNING));
    }
}
