package ddns.wadosm.groomlet.api;

import ddns.wadosm.groomlet.crawl.CrawlService;
import ddns.wadosm.groomlet.group.Facet;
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
    private static final String FACET_SEPARATOR = ":";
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

    /** The changed group; an object, because a bare string body is not valid JSON for the page. */
    @Serdeable
    public record GroupId(String id) {

        static GroupId of(OfferGroup group) {
            return new GroupId(group.id());
        }
    }

    /**
     * @param inc per facet, values one of which a place must have: {@code water:yes,floor:ground,floor:first}
     * @param exc values a place must not have: {@code use:office,floor:above1}
     * @param rest only the places {@code inc} and {@code exc} drop
     */
    @Get
    public List<GroupViews.Summary> list(@QueryValue(defaultValue = "active") String view,
                                         @Nullable @QueryValue Double areaMin,
                                         @Nullable @QueryValue Double areaMax,
                                         @Nullable @QueryValue Double priceMin,
                                         @Nullable @QueryValue Double priceMax,
                                         @Nullable @QueryValue String q,
                                         @QueryValue(defaultValue = "newest") String sort,
                                         @Nullable @QueryValue String inc,
                                         @Nullable @QueryValue String exc,
                                         @Nullable @QueryValue Boolean rest) {
        return views.list(new GroupFilter(enumValue(GroupFilter.View.class, view), areaMin, areaMax, priceMin, priceMax, q,
                enumValue(GroupFilter.Sort.class, sort), facetValues(inc), facetValues(exc), Boolean.TRUE.equals(rest)));
    }

    /** "water:yes,floor:ground" by facet; unknown facets are ignored, so an old link still works. */
    static Map<Facet, Set<String>> facetValues(@Nullable String list) {
        if (blank(list)) {
            return Map.of();
        }
        return Arrays.stream(list.split(",")).map(String::strip).filter(item -> item.contains(FACET_SEPARATOR))
                .flatMap(item -> Facet.byApiName(item.substring(0, item.indexOf(FACET_SEPARATOR)))
                        .map(facet -> Map.entry(facet, item.substring(item.indexOf(FACET_SEPARATOR) + 1))).stream())
                .collect(Collectors.groupingBy(Map.Entry::getKey, Collectors.mapping(Map.Entry::getValue, Collectors.toSet())));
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
        return found(groups.favorite(id, toggle.on()).map(GroupId::of));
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
        return found(groups.dismiss(id, toggle.on()).map(GroupId::of));
    }

    @Post("/{id}/split")
    public HttpResponse<?> split(@PathVariable String id, @Body SplitRequest request) {
        return found(groups.split(id, request.offerId()).map(GroupId::of));
    }

    @Post("/{id}/merge")
    public HttpResponse<?> merge(@PathVariable String id, @Body MergeRequest request) {
        return found(groups.merge(id, request.otherGroupId()).map(GroupId::of));
    }

    private static HttpResponse<?> found(Optional<?> value) {
        return value.<HttpResponse<?>>map(HttpResponse::ok).orElseGet(() -> HttpResponse.notFound(new Problem(NOT_FOUND)));
    }

    private static <E extends Enum<E>> E enumValue(Class<E> type, String value) {
        return Enum.valueOf(type, value.toUpperCase(Locale.ROOT).replace('-', '_'));
    }
}
