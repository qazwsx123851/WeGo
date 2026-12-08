package com.wego.service;

import com.wego.dto.response.InviteLinkResponse;
import com.wego.dto.response.TripResponse;
import com.wego.entity.Role;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * What the members sheet shows (templates/member/fragments.html): the people of a trip, the
 * invite link, and one person with what the trip's owner may do about them.
 *
 * People who have a place in the trip without an account of their own (the entity calls
 * them ghost members) are shown as 「還沒加入」.
 *
 * @contract
 *   - calledBy: MemberWebController, DemoTripController
 */
@Component
public class MemberViewHelper {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("MM/dd");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    /** How long a new invite link can be used, in days. */
    public static final int INVITE_DAYS = 7;

    /**
     * One person of the trip.
     *
     * @param id the user's id, or the placeholder's
     * @param name their name
     * @param tone the avatar colour (the same as on the trip's other pages)
     * @param waiting has a place in the trip but no account yet
     * @param me the person looking
     * @param role owner, editor, viewer or waiting
     * @param roleLabel 「建立者」「編輯者」「檢視者」「還沒加入」
     * @param roleTone the tag's tone; null for the neutral one
     * @param href where the owner manages them; null when there is nothing to manage
     */
    public record Person(UUID id, String name, int tone, boolean waiting, boolean me, String role,
                         String roleLabel, String roleTone, String href) {}

    /**
     * The link that lets someone join.
     *
     * @param url the address to send
     * @param until 「11/29 週日 22:30 前有效」
     * @param roleLabel what someone who joins with it becomes: 「編輯者」 or 「檢視者」
     */
    public record Invite(String url, String until, String roleLabel) {}

    /**
     * The sheet with everyone.
     *
     * @param count 「4 人」 or 「4 人，1 位還沒加入」
     * @param people the owner first, then the others in the trip's order, then who is waiting
     * @param owner the person looking owns the trip
     * @param canInvite the person looking may make an invite link
     * @param invite the link in use; null when there is none
     * @param shareUrl the address of the link the trip is shared with (anyone who holds it
     *                 reads the trip without signing in); null when the trip is not shared
     *                 or the person looking may not hand it out
     * @param canLeave the person looking may leave (every member but the owner)
     */
    public record Sheet(String count, List<Person> people, boolean owner, boolean canInvite, Invite invite,
                        String shareUrl, boolean canLeave) {}

    /**
     * Someone the owner can merge a placeholder's records into.
     *
     * @param id the user's id
     * @param name their name
     */
    public record Target(UUID id, String name) {}

    /**
     * One person, for the owner.
     *
     * @param person who
     * @param editor they may edit now (the other choice is viewing only)
     * @param targets for someone waiting: the members their records can be given to
     */
    public record Detail(Person person, boolean editor, List<Target> targets) {}

    /**
     * Builds the sheet with everyone, for a trip that is not shared with a link.
     *
     * @contract
     *   - post: as the sheet with shareUrl null
     */
    public Sheet sheet(List<TripResponse.MemberSummary> members, UUID viewerId, boolean owner, boolean canInvite,
                       InviteLinkResponse link, String tripBase, ZoneId zone) {
        return sheet(members, viewerId, owner, canInvite, link, null, tripBase, zone);
    }

    /**
     * Builds the sheet with everyone.
     *
     * @contract
     *   - pre: members is the trip's member list; viewerId is one of them, or the id of
     *          the share link the person looking reads through
     *   - post: people has the owner first, then who has joined, then who is waiting, each
     *           group in the list's order; a person's tone is their place in the list
     *   - post: only the owner gets a link to manage each of the others
     *   - post: invite is null unless canInvite and link != null; it says the link's own role
     *   - post: shareUrl is null unless canInvite
     *   - post: canLeave only for a member who does not own the trip: someone reading
     *           through a share link has nothing to leave
     *
     * @param members the trip's members, placeholders included
     * @param viewerId who is looking
     * @param owner whether they own the trip
     * @param canInvite whether they may invite
     * @param link the invite link in use, may be null
     * @param shareUrl the address of the trip's share link, null when it is not shared
     * @param tripBase where the trip's pages start
     * @param zone the viewer's time zone, for the link's last moment
     * @return the sheet
     */
    public Sheet sheet(List<TripResponse.MemberSummary> members, UUID viewerId, boolean owner, boolean canInvite,
                       InviteLinkResponse link, String shareUrl, String tripBase, ZoneId zone) {
        List<TripResponse.MemberSummary> all = members != null ? members : List.of();
        List<Person> people = new ArrayList<>();
        int waiting = 0;
        for (TripResponse.MemberSummary member : all) {
            Person person = person(member, all, viewerId, owner, tripBase);
            people.add(person);
            if (person.waiting()) {
                waiting++;
            }
        }
        // The owner, then who has joined, then who is waiting; otherwise as the trip lists them
        people.sort(java.util.Comparator.comparingInt(person ->
                "owner".equals(person.role()) ? 0 : person.waiting() ? 2 : 1));
        String count = waiting > 0 ? all.size() + " 人，" + waiting + " 位還沒加入" : all.size() + " 人";
        Invite invite = canInvite && link != null && link.getInviteUrl() != null
                ? new Invite(link.getInviteUrl(), until(link, zone),
                        roleLabel(link.getRole() != null ? link.getRole() : Role.EDITOR))
                : null;
        boolean member = people.stream().anyMatch(Person::me);
        return new Sheet(count, List.copyOf(people), owner, canInvite, invite, canInvite ? shareUrl : null,
                member && !owner);
    }

    /**
     * Builds one person for the owner.
     *
     * @contract
     *   - pre: members is the trip's member list
     *   - post: null when memberId is not in the list, is the owner, or is the viewer: there
     *           is nothing to manage about them
     *   - post: targets lists the members with an account who do not own the trip, and only
     *           for someone waiting
     *
     * @param members the trip's members, placeholders included
     * @param memberId who to show
     * @param viewerId who is looking (the owner)
     * @param tripBase where the trip's pages start
     * @return the person, or null
     */
    public Detail detail(List<TripResponse.MemberSummary> members, UUID memberId, UUID viewerId, String tripBase) {
        if (members == null || memberId == null) {
            return null;
        }
        TripResponse.MemberSummary found = members.stream()
                .filter(member -> memberId.equals(member.getUserId()))
                .findFirst()
                .orElse(null);
        if (found == null || memberId.equals(viewerId) || (!found.isGhost() && found.getRole() == Role.OWNER)) {
            return null;
        }
        List<Target> targets = found.isGhost()
                ? members.stream()
                        .filter(member -> !member.isGhost() && member.getRole() != Role.OWNER)
                        .map(member -> new Target(member.getUserId(), nameOf(member)))
                        .toList()
                : List.of();
        return new Detail(person(found, members, viewerId, true, tripBase), found.getRole() == Role.EDITOR, targets);
    }

    /** The name to show for a member; never empty. */
    public static String nameOf(TripResponse.MemberSummary member) {
        String name = member != null ? member.getNickname() : null;
        return name == null || name.isBlank() ? "沒有名字的成員" : name;
    }

    /** 「編輯者」 or 「檢視者」, for a message about a changed role. */
    public static String roleLabel(Role role) {
        return switch (role) {
            case OWNER -> "建立者";
            case EDITOR -> "編輯者";
            case VIEWER -> "檢視者";
        };
    }

    private Person person(TripResponse.MemberSummary member, List<TripResponse.MemberSummary> all, UUID viewerId,
                          boolean owner, String tripBase) {
        boolean waiting = member.isGhost();
        boolean me = !waiting && member.getUserId() != null && member.getUserId().equals(viewerId);
        Role role = member.getRole();
        String key;
        String label;
        String tone;
        if (waiting) {
            key = "waiting";
            label = "還沒加入";
            tone = "dash";
        } else if (role == Role.OWNER) {
            key = "owner";
            label = roleLabel(Role.OWNER);
            tone = "ink";
        } else if (role == Role.EDITOR) {
            key = "editor";
            label = roleLabel(Role.EDITOR);
            tone = "accent";
        } else {
            key = "viewer";
            label = roleLabel(Role.VIEWER);
            tone = null;
        }
        boolean manageable = owner && !me && (waiting || role != Role.OWNER) && member.getUserId() != null;
        return new Person(member.getUserId(), nameOf(member), TodoViewHelper.toneOf(member.getUserId(), all), waiting,
                me, key, label, tone, manageable ? tripBase + "/members/" + member.getUserId() : null);
    }

    private static String until(InviteLinkResponse link, ZoneId zone) {
        return link.getExpiresAt() != null ? untilText(link.getExpiresAt(), zone) : null;
    }

    /**
     * Until when an invite can be used, in the reader's time zone.
     *
     * @contract
     *   - pre: end != null, zone != null
     *   - post: 「11/29 週日 22:30 前有效」
     *   - calledBy: MemberViewHelper#sheet, InviteController
     *
     * @param end the invite's last moment
     * @param zone the reader's time zone
     * @return the text
     */
    public static String untilText(Instant end, ZoneId zone) {
        var local = end.atZone(zone);
        return DAY.format(local) + " " + local.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.TAIWAN)
                + " " + TIME.format(local) + " 前有效";
    }
}
