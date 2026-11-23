package ddns.wadosm.groomlet.api;

import ddns.wadosm.groomlet.crawl.CrawlService;
import ddns.wadosm.groomlet.crawl.CrawlState;
import ddns.wadosm.groomlet.crawl.SourceRun;
import ddns.wadosm.groomlet.enrich.EnrichmentService;
import ddns.wadosm.groomlet.group.GroupService;
import ddns.wadosm.groomlet.location.Gazetteer;
import ddns.wadosm.groomlet.location.Locator;
import ddns.wadosm.groomlet.zone.SearchZone;
import ddns.wadosm.groomlet.zone.ZoneArea;
import ddns.wadosm.groomlet.zone.ZoneClassifier;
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
    private static final String LLM_RUNNING = "Model językowy już czyta oferty.";

    private final CrawlService crawl;
    private final GroupService groups;
    private final SearchZone zone;
    private final ZoneClassifier classifier;
    private final Locator locator;
    private final Gazetteer gazetteer;
    private final EnrichmentService enrichment;

    @Serdeable
    public record RegroupResult(int groups) {
    }

    @Serdeable
    public record SourceStatus(String id, String label, @Nullable SourceRun lastRun) {
    }

    /**
     * @param areas     outlines of Służew and Ksawerów (drawn on the map)
     * @param districts the districts of the range with their MSI quarters (the filters)
     */
    @Serdeable
    public record Status(boolean running, CrawlState state, List<SourceStatus> sources, String zone, List<ZoneArea> areas,
                         List<District> districts, EnrichmentService.Progress llm, String gazetteer) {
    }

    @Serdeable
    public record District(String name, List<String> quarters) {
    }

    @Get("/status")
    public Status status() {
        List<SourceStatus> sources = crawl.adapters().stream()
                .map(adapter -> new SourceStatus(adapter.id(), adapter.label(), crawl.lastRun(adapter.id()).orElse(null)))
                .toList();
        List<District> districts = locator.targets().stream().map(name -> new District(name, gazetteer.quarterNames(name))).toList();
        return new Status(crawl.running(), crawl.crawlState(), sources, classifier.describe(), zone.areas(), districts, enrichment.progress(),
                gazetteer.source());
    }

    @Post("/regroup")
    public HttpResponse<?> regroup() {
        if (crawl.running()) {
            return HttpResponse.status(HttpStatus.CONFLICT).body(new Problem(ALREADY_RUNNING));
        }
        return HttpResponse.ok(new RegroupResult(groups.regroup()));
    }

    /**
     * Reads unread offers with the language model now (the job does it every few minutes when enabled).
     */
    @Post("/enrich")
    public HttpResponse<?> enrich() {
        if (enrichment.progress().running()) {
            return HttpResponse.status(HttpStatus.CONFLICT).body(new Problem(LLM_RUNNING));
        }
        Thread.ofVirtual().name("enrich").start(enrichment::runBatch);
        return HttpResponse.accepted();
    }

    @Post("/crawl")
    public HttpResponse<?> start(@Nullable @QueryValue String source) {
        return crawl.start(Optional.ofNullable(source).filter(value -> !value.isBlank()))
                ? HttpResponse.accepted()
                : HttpResponse.status(HttpStatus.CONFLICT).body(new Problem(ALREADY_RUNNING));
    }
}
