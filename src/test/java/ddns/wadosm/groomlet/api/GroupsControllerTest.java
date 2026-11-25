package ddns.wadosm.groomlet.api;

import ddns.wadosm.groomlet.crawl.CrawlService;
import ddns.wadosm.groomlet.group.GroupService;
import ddns.wadosm.groomlet.group.GroupViews;
import ddns.wadosm.groomlet.offer.OfferGroup;
import io.micronaut.http.HttpResponse;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GroupsControllerTest {

    private static final String GROUP_ID = "g1";

    private final GroupService groups = mock(GroupService.class);
    private final GroupsController controller = new GroupsController(mock(GroupViews.class), groups, mock(CrawlService.class));

    @Test
    void actionAnswersWithAnObjectThePageCanParse() {
        when(groups.dismiss(GROUP_ID, true)).thenReturn(Optional.of(OfferGroup.builder().id(GROUP_ID).build()));

        HttpResponse<?> response = controller.dismiss(GROUP_ID, new GroupsController.Toggle(true));

        assertThat(response.body()).isEqualTo(new GroupsController.GroupId(GROUP_ID));
    }
}
