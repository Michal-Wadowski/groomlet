package ddns.wadosm.groomlet.api;

import ddns.wadosm.groomlet.crawl.CrawlService;
import ddns.wadosm.groomlet.enrich.OfferFacts;
import ddns.wadosm.groomlet.group.GroupFilter;
import ddns.wadosm.groomlet.group.GroupService;
import ddns.wadosm.groomlet.group.GroupViews;
import ddns.wadosm.groomlet.offer.OfferGroup;
import io.micronaut.core.annotation.Nullable;
import io.micronaut.http.HttpResponse;
import io.micronaut.http.HttpStatus;
import io.micronaut.http.annotation.Body;
import io.micronaut.http.annotation.Controller;
import io.micronaut.http.annotation.Get;
import io.micronaut.http.annotation.PathVariable;
import io.micronaut.http.annotation.Post;
import io.micronaut.http.annotation.QueryValue;
import io.micronaut.serde.annotation.Serdeable;
import lombok.RequiredArgsConstructor;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Controller("/api/groups")
@RequiredArgsConstructor
public class GroupsController {

    private static final String NOT_FOUND = "Nie ma takiej oferty (odśwież listę).";
    private static final String CRAWL_RUNNING = "Wyszukiwanie trwa, spróbuj po jego końcu.";

    private final GroupViews views;
    private final GroupService groups;
    private final CrawlService crawl;

    @Serdeable
    public record Toggle(boolean on) {
    }

    @Serdeable
    public record SplitRequest(String offerId) {
    }

    @Serdeable
    public record MergeRequest(String otherGroupId) {
    }

    @Get
    public List<GroupViews.Summary> list(@QueryValue(defaultValue = "active") String view,
                                         @Nullable @QueryValue Double areaMin,
                                         @Nullable @QueryValue Double areaMax,
                                         @Nullable @QueryValue Double priceMin,
                                         @Nullable @QueryValue Double priceMax,
                                         @Nullable @QueryValue String source,
                                         @Nullable @QueryValue String q,
                                         @QueryValue(defaultValue = "newest") String sort,
                                         @Nullable @QueryValue String district,
                                         @Nullable @QueryValue String quarter,
                                         @Nullable @QueryValue Boolean core,
                                         @Nullable @QueryValue Integer maxFloor,
                                         @Nullable @QueryValue String use,
                                         @Nullable @QueryValue String features) {
        Set<GroupFilter.Feature> required = blank(features) ? Set.of() : Arrays.stream(features.split(","))
                .filter(value -> !value.isBlank()).map(value -> enumValue(GroupFilter.Feature.class, value.strip()))
                .collect(Collectors.toSet());
        return views.list(new GroupFilter(enumValue(GroupFilter.View.class, view), areaMin, areaMax, priceMin, priceMax,
                blank(source) ? null : source, q, enumValue(GroupFilter.Sort.class, sort), blank(district) ? null : district,
                blank(quarter) ? null : quarter, Boolean.TRUE.equals(core), maxFloor,
                blank(use) ? null : enumValue(OfferFacts.Use.class, use), required));
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    @Get("/{id}")
    public HttpResponse<?> detail(@PathVariable String id) {
        return found(views.detail(id));
    }

    @Post("/{id}/favorite")
    public HttpResponse<?> favorite(@PathVariable String id, @Body Toggle toggle) {
        return found(groups.favorite(id, toggle.on()).map(OfferGroup::id));
    }

    /** Reads the place's offer pages again now (after an adapter fix); the place keeps its id. */
    @Post("/{id}/refresh")
    public HttpResponse<?> refresh(@PathVariable String id) {
        GroupService.Snapshot snapshot = groups.snapshot();
        Optional<OfferGroup> group = snapshot.groups().stream().filter(candidate -> candidate.id().equals(id)).findFirst();
        if (group.isEmpty()) {
            return HttpResponse.notFound(new Problem(NOT_FOUND));
        }
        return crawl.refresh(snapshot.members(group.get()))
                .<HttpResponse<?>>map(read -> HttpResponse.ok(Map.of("read", read)))
                .orElseGet(() -> HttpResponse.status(HttpStatus.CONFLICT).body(new Problem(CRAWL_RUNNING)));
    }

    @Post("/{id}/dismiss")
    public HttpResponse<?> dismiss(@PathVariable String id, @Body Toggle toggle) {
        return found(groups.dismiss(id, toggle.on()).map(OfferGroup::id));
    }

    @Post("/{id}/split")
    public HttpResponse<?> split(@PathVariable String id, @Body SplitRequest request) {
        return found(groups.split(id, request.offerId()).map(OfferGroup::id));
    }

    @Post("/{id}/merge")
    public HttpResponse<?> merge(@PathVariable String id, @Body MergeRequest request) {
        return found(groups.merge(id, request.otherGroupId()).map(OfferGroup::id));
    }

    private static HttpResponse<?> found(Optional<?> value) {
        return value.<HttpResponse<?>>map(HttpResponse::ok).orElseGet(() -> HttpResponse.notFound(new Problem(NOT_FOUND)));
    }

    private static <E extends Enum<E>> E enumValue(Class<E> type, String value) {
        return Enum.valueOf(type, value.toUpperCase(Locale.ROOT).replace('-', '_'));
    }
}
