package ddns.wadosm.groomlet.api;

import ddns.wadosm.groomlet.group.GroupFilter;
import ddns.wadosm.groomlet.group.GroupService;
import ddns.wadosm.groomlet.group.GroupViews;
import ddns.wadosm.groomlet.offer.OfferGroup;
import io.micronaut.core.annotation.Nullable;
import io.micronaut.http.HttpResponse;
import io.micronaut.http.annotation.Body;
import io.micronaut.http.annotation.Controller;
import io.micronaut.http.annotation.Get;
import io.micronaut.http.annotation.PathVariable;
import io.micronaut.http.annotation.Post;
import io.micronaut.http.annotation.QueryValue;
import io.micronaut.serde.annotation.Serdeable;
import lombok.RequiredArgsConstructor;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

@Controller("/api/groups")
@RequiredArgsConstructor
public class GroupsController {

    private static final String NOT_FOUND = "Nie ma takiej oferty (odśwież listę).";

    private final GroupViews views;
    private final GroupService groups;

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
                                         @QueryValue(defaultValue = "newest") String sort) {
        return views.list(new GroupFilter(enumValue(GroupFilter.View.class, view), areaMin, areaMax, priceMin, priceMax,
                source == null || source.isBlank() ? null : source, q, enumValue(GroupFilter.Sort.class, sort)));
    }

    @Get("/{id}")
    public HttpResponse<?> detail(@PathVariable String id) {
        return found(views.detail(id));
    }

    @Post("/{id}/favorite")
    public HttpResponse<?> favorite(@PathVariable String id, @Body Toggle toggle) {
        return found(groups.favorite(id, toggle.on()).map(OfferGroup::id));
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
