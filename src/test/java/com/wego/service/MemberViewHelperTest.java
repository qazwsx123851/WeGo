package com.wego.service;

import com.wego.dto.response.InviteLinkResponse;
import com.wego.dto.response.TripResponse;
import com.wego.entity.Role;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("MemberViewHelper")
class MemberViewHelperTest {

    private static final ZoneId TAIPEI = ZoneId.of("Asia/Taipei");
    private static final String BASE = "/trips/t1";

    private final MemberViewHelper helper = new MemberViewHelper();

    private UUID ming;
    private UUID meika;
    private UUID dahui;
    private UUID zhe;
    private List<TripResponse.MemberSummary> members;

    @BeforeEach
    void setUp() {
        ming = UUID.randomUUID();
        meika = UUID.randomUUID();
        dahui = UUID.randomUUID();
        zhe = UUID.randomUUID();
        // Not in the order they are shown in: the owner is second
        members = List.of(
                member(meika, "美香", Role.EDITOR, false),
                member(ming, "小明", Role.OWNER, false),
                member(zhe, "阿哲", null, true),
                member(dahui, "大輝", Role.VIEWER, false));
    }

    private static TripResponse.MemberSummary member(UUID id, String name, Role role, boolean ghost) {
        return TripResponse.MemberSummary.builder().userId(id).nickname(name).role(role).isGhost(ghost).build();
    }

    private static InviteLinkResponse link(String expires) {
        return InviteLinkResponse.builder().inviteUrl("https://wego.example/invite/tok")
                .expiresAt(Instant.parse(expires)).build();
    }

    @Nested
    @DisplayName("sheet")
    class SheetTests {

        @Test
        @DisplayName("the owner first, then who has joined, then who is waiting; the colour is the place in the trip's own list")
        void sheet_order() {
            MemberViewHelper.Sheet sheet = helper.sheet(members, ming, true, true, null, BASE, TAIPEI);

            assertThat(sheet.people()).extracting(MemberViewHelper.Person::name)
                    .containsExactly("小明", "美香", "大輝", "阿哲");
            assertThat(sheet.people()).extracting(MemberViewHelper.Person::tone).containsExactly(1, 0, 3, 2);
            assertThat(sheet.count()).isEqualTo("4 人，1 位還沒加入");
        }

        @Test
        @DisplayName("what each person is: a key for the page, a label and a tone for the tag")
        void sheet_roles() {
            MemberViewHelper.Sheet sheet = helper.sheet(members, ming, true, true, null, BASE, TAIPEI);

            assertThat(sheet.people()).extracting(MemberViewHelper.Person::role)
                    .containsExactly("owner", "editor", "viewer", "waiting");
            assertThat(sheet.people()).extracting(MemberViewHelper.Person::roleLabel)
                    .containsExactly("建立者", "編輯者", "檢視者", "還沒加入");
            assertThat(sheet.people()).extracting(MemberViewHelper.Person::roleTone)
                    .containsExactly("ink", "accent", null, "dash");
            assertThat(sheet.people()).extracting(MemberViewHelper.Person::waiting)
                    .containsExactly(false, false, false, true);
        }

        @Test
        @DisplayName("the owner gets a link to each of the others, not to themselves")
        void sheet_ownerLinks() {
            MemberViewHelper.Sheet sheet = helper.sheet(members, ming, true, true, null, BASE, TAIPEI);

            assertThat(sheet.people()).extracting(MemberViewHelper.Person::href).containsExactly(
                    null, BASE + "/members/" + meika, BASE + "/members/" + dahui, BASE + "/members/" + zhe);
            assertThat(sheet.people()).extracting(MemberViewHelper.Person::me).containsExactly(true, false, false, false);
            assertThat(sheet.owner()).isTrue();
            assertThat(sheet.canLeave()).isFalse();
        }

        @Test
        @DisplayName("anyone else gets no link, and may leave")
        void sheet_others() {
            MemberViewHelper.Sheet sheet = helper.sheet(members, meika, false, true, null, BASE, TAIPEI);

            assertThat(sheet.people()).allSatisfy(person -> assertThat(person.href()).isNull());
            assertThat(sheet.people()).filteredOn(MemberViewHelper.Person::me)
                    .extracting(MemberViewHelper.Person::name).containsExactly("美香");
            assertThat(sheet.owner()).isFalse();
            assertThat(sheet.canLeave()).isTrue();
        }

        @Test
        @DisplayName("someone reading through the share link is nobody on the list: nothing to manage, nothing to leave")
        void sheet_shareReader() {
            MemberViewHelper.Sheet sheet = helper.sheet(members, UUID.randomUUID(), false, false, null,
                    "https://wego.example/share/tok", BASE, TAIPEI);

            assertThat(sheet.people()).hasSize(members.size()).noneMatch(MemberViewHelper.Person::me);
            assertThat(sheet.people()).allSatisfy(person -> assertThat(person.href()).isNull());
            assertThat(sheet.canLeave()).isFalse();
            // The address is the key to the trip: not for someone who may not hand it out
            assertThat(sheet.shareUrl()).isNull();
        }

        @Test
        @DisplayName("the share link's address is given to those who may invite, and only when the trip is shared")
        void sheet_shareUrl() {
            assertThat(helper.sheet(members, ming, true, true, null, "https://wego.example/share/tok", BASE, TAIPEI).shareUrl())
                    .isEqualTo("https://wego.example/share/tok");
            assertThat(helper.sheet(members, ming, true, true, null, null, BASE, TAIPEI).shareUrl()).isNull();
            assertThat(helper.sheet(members, ming, true, true, null, BASE, TAIPEI).shareUrl()).isNull();
        }

        @Test
        @DisplayName("nobody waiting: only how many people")
        void sheet_countPlain() {
            MemberViewHelper.Sheet sheet = helper.sheet(List.of(member(ming, "小明", Role.OWNER, false)), ming, true, true,
                    null, BASE, TAIPEI);

            assertThat(sheet.count()).isEqualTo("1 人");
        }

        @Test
        @DisplayName("no members at all: an empty sheet, not an error")
        void sheet_none() {
            MemberViewHelper.Sheet sheet = helper.sheet(null, ming, false, false, null, BASE, TAIPEI);

            assertThat(sheet.people()).isEmpty();
            assertThat(sheet.count()).isEqualTo("0 人");
        }

        @Test
        @DisplayName("a member without a name still has one to show")
        void sheet_noName() {
            MemberViewHelper.Sheet sheet = helper.sheet(List.of(member(ming, " ", Role.OWNER, false)), ming, true, true,
                    null, BASE, TAIPEI);

            assertThat(sheet.people().get(0).name()).isEqualTo("沒有名字的成員");
        }
    }

    @Nested
    @DisplayName("invite link")
    class InviteTests {

        @Test
        @DisplayName("the link's last moment is said in the reader's time zone")
        void invite_zone() {
            InviteLinkResponse link = link("2026-11-29T16:30:00Z");

            assertThat(helper.sheet(members, ming, true, true, link, BASE, TAIPEI).invite().until())
                    .isEqualTo("11/30 週一 00:30 前有效");
            assertThat(helper.sheet(members, ming, true, true, link, BASE, ZoneId.of("America/Los_Angeles")).invite().until())
                    .isEqualTo("11/29 週日 08:30 前有效");
            assertThat(helper.sheet(members, ming, true, true, link, BASE, TAIPEI).invite().url())
                    .isEqualTo("https://wego.example/invite/tok");
        }

        @Test
        @DisplayName("what someone who joins becomes is the link's own role; a link that does not say makes editors")
        void invite_role() {
            InviteLinkResponse viewing = InviteLinkResponse.builder().inviteUrl("https://wego.example/invite/v")
                    .role(Role.VIEWER).expiresAt(Instant.parse("2026-11-29T16:30:00Z")).build();
            InviteLinkResponse editing = InviteLinkResponse.builder().inviteUrl("https://wego.example/invite/e")
                    .role(Role.EDITOR).expiresAt(Instant.parse("2026-11-29T16:30:00Z")).build();

            assertThat(helper.sheet(members, ming, true, true, viewing, BASE, TAIPEI).invite().roleLabel()).isEqualTo("檢視者");
            assertThat(helper.sheet(members, ming, true, true, editing, BASE, TAIPEI).invite().roleLabel()).isEqualTo("編輯者");
            assertThat(helper.sheet(members, ming, true, true, link("2026-11-29T16:30:00Z"), BASE, TAIPEI).invite().roleLabel())
                    .isEqualTo("編輯者");
        }

        @Test
        @DisplayName("no link, or someone who may not invite: nothing to show")
        void invite_none() {
            assertThat(helper.sheet(members, ming, true, true, null, BASE, TAIPEI).invite()).isNull();
            assertThat(helper.sheet(members, dahui, false, false, link("2026-11-29T16:30:00Z"), BASE, TAIPEI).invite()).isNull();
            assertThat(helper.sheet(members, dahui, false, false, null, BASE, TAIPEI).canInvite()).isFalse();
        }
    }

    @Nested
    @DisplayName("detail")
    class DetailTests {

        @Test
        @DisplayName("someone who has joined: whether they may edit now; nobody to merge into")
        void detail_joined() {
            MemberViewHelper.Detail editor = helper.detail(members, meika, ming, BASE);
            MemberViewHelper.Detail viewer = helper.detail(members, dahui, ming, BASE);

            assertThat(editor.person().name()).isEqualTo("美香");
            assertThat(editor.person().href()).isEqualTo(BASE + "/members/" + meika);
            assertThat(editor.editor()).isTrue();
            assertThat(editor.targets()).isEmpty();
            assertThat(viewer.editor()).isFalse();
        }

        @Test
        @DisplayName("someone waiting: their records can go to the members with an account who do not own the trip")
        void detail_waiting() {
            MemberViewHelper.Detail detail = helper.detail(members, zhe, ming, BASE);

            assertThat(detail.person().waiting()).isTrue();
            assertThat(detail.targets()).extracting(MemberViewHelper.Target::name).containsExactly("美香", "大輝");
            assertThat(detail.targets()).extracting(MemberViewHelper.Target::id).containsExactly(meika, dahui);
        }

        @Test
        @DisplayName("nothing to manage: the owner, oneself, someone who is not in the trip, no id")
        void detail_nothing() {
            assertThat(helper.detail(members, ming, meika, BASE)).isNull();
            assertThat(helper.detail(members, ming, ming, BASE)).isNull();
            assertThat(helper.detail(members, UUID.randomUUID(), ming, BASE)).isNull();
            assertThat(helper.detail(members, null, ming, BASE)).isNull();
            assertThat(helper.detail(null, meika, ming, BASE)).isNull();
        }
    }

    @Nested
    @DisplayName("words")
    class WordTests {

        @Test
        @DisplayName("the roles' names")
        void roleLabels() {
            assertThat(MemberViewHelper.roleLabel(Role.OWNER)).isEqualTo("建立者");
            assertThat(MemberViewHelper.roleLabel(Role.EDITOR)).isEqualTo("編輯者");
            assertThat(MemberViewHelper.roleLabel(Role.VIEWER)).isEqualTo("檢視者");
        }
    }
}
