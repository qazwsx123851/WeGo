package com.wego.service;

import com.wego.testsupport.TestPermissions;
import com.wego.domain.permission.PermissionChecker;
import com.wego.entity.ShareLink;
import com.wego.exception.ForbiddenException;
import com.wego.exception.ResourceNotFoundException;
import com.wego.repository.ShareLinkRepository;
import com.wego.repository.TripRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;
import java.util.UUID;
import com.wego.events.TripChanged;
import com.wego.events.TripArea;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for ShareLinkService: who may share a trip, what a link is, and that stopping
 * ends it for whoever was reading.
 */
@Tag("fast")
@ExtendWith(MockitoExtension.class)
@DisplayName("ShareLinkService Unit Tests")
class ShareLinkServiceTest {

    private static final String BASE = "https://planpin.example";

    @Mock
    private ShareLinkRepository shareLinkRepository;
    @Mock
    private TripRepository tripRepository;
    @Mock
    private PermissionChecker permissionChecker;
    @Mock
    private ApplicationEventPublisher events;

    @InjectMocks
    private ShareLinkService service;

    private UUID tripId;
    private UUID userId;

    @BeforeEach
    void setUp() {
        TestPermissions.enforce(permissionChecker);
        tripId = UUID.randomUUID();
        userId = UUID.randomUUID();
        ReflectionTestUtils.setField(service, "baseUrl", BASE);
    }

    private ShareLink link() {
        return ShareLink.builder().id(UUID.randomUUID()).tripId(tripId).token("tok-123").createdBy(userId).build();
    }

    @Nested
    @DisplayName("start")
    class Start {

        @Test
        @DisplayName("makes the trip's link, says where it is, and tells the open pages")
        void start_byAnEditor_shouldMakeTheLink() {
            when(tripRepository.existsById(tripId)).thenReturn(true);
            when(permissionChecker.canInvite(tripId, userId)).thenReturn(true);
            when(shareLinkRepository.findByTripId(tripId)).thenReturn(Optional.empty());
            when(shareLinkRepository.save(any(ShareLink.class))).thenAnswer(call -> {
                ShareLink saved = call.getArgument(0);
                saved.setId(UUID.randomUUID());
                return saved;
            });

            String address = service.start(tripId, userId);

            ArgumentCaptor<ShareLink> saved = ArgumentCaptor.forClass(ShareLink.class);
            verify(shareLinkRepository).save(saved.capture());
            assertThat(saved.getValue().getTripId()).isEqualTo(tripId);
            assertThat(saved.getValue().getCreatedBy()).isEqualTo(userId);
            // 32 random bytes, written for an address
            assertThat(saved.getValue().getToken()).matches("[A-Za-z0-9_-]{43}");
            assertThat(address).isEqualTo(BASE + "/share/" + saved.getValue().getToken());
            verify(permissionChecker).forget(tripId, saved.getValue().getId());
            verify(events).publishEvent(new TripChanged(tripId, TripArea.MEMBERS, userId));
        }

        @Test
        @DisplayName("a trip that is shared already keeps its link: the address people have goes on working")
        void start_whenAlreadyShared_shouldKeepTheLink() {
            when(tripRepository.existsById(tripId)).thenReturn(true);
            when(permissionChecker.canInvite(tripId, userId)).thenReturn(true);
            when(shareLinkRepository.findByTripId(tripId)).thenReturn(Optional.of(link()));

            assertThat(service.start(tripId, userId)).isEqualTo(BASE + "/share/tok-123");

            verify(shareLinkRepository, never()).save(any());
            verifyNoInteractions(events);
        }

        @Test
        @DisplayName("a viewer may not share the trip")
        void start_byAViewer_shouldBeRefused() {
            when(tripRepository.existsById(tripId)).thenReturn(true);
            when(permissionChecker.canInvite(tripId, userId)).thenReturn(false);

            assertThatThrownBy(() -> service.start(tripId, userId)).isInstanceOf(ForbiddenException.class);

            verify(shareLinkRepository, never()).save(any());
        }

        @Test
        @DisplayName("a trip that does not exist")
        void start_withoutATrip_shouldNotBeFound() {
            when(tripRepository.existsById(tripId)).thenReturn(false);

            assertThatThrownBy(() -> service.start(tripId, userId)).isInstanceOf(ResourceNotFoundException.class);
        }
    }

    @Nested
    @DisplayName("stop")
    class Stop {

        @Test
        @DisplayName("deletes the link and forgets what was remembered about its reader, so reading ends at once")
        void stop_shouldDeleteAndForget() {
            ShareLink link = link();
            when(permissionChecker.canInvite(tripId, userId)).thenReturn(true);
            when(shareLinkRepository.findByTripId(tripId)).thenReturn(Optional.of(link));

            service.stop(tripId, userId);

            verify(shareLinkRepository).delete(link);
            verify(permissionChecker).forget(tripId, link.getId());
            verify(events).publishEvent(new TripChanged(tripId, TripArea.MEMBERS, userId));
        }

        @Test
        @DisplayName("a trip that was not shared: nothing happens")
        void stop_whenNotShared_shouldDoNothing() {
            when(permissionChecker.canInvite(tripId, userId)).thenReturn(true);
            when(shareLinkRepository.findByTripId(tripId)).thenReturn(Optional.empty());

            service.stop(tripId, userId);

            verify(shareLinkRepository, never()).delete(any());
            verifyNoInteractions(events);
        }

        @Test
        @DisplayName("a viewer may not stop it either")
        void stop_byAViewer_shouldBeRefused() {
            when(permissionChecker.canInvite(tripId, userId)).thenReturn(false);

            assertThatThrownBy(() -> service.stop(tripId, userId)).isInstanceOf(ForbiddenException.class);

            verify(shareLinkRepository, never()).delete(any());
        }
    }

    @Nested
    @DisplayName("addressOf, isShared, open")
    class Reading {

        @Test
        @DisplayName("the address is for those who may hand it out; a viewer is refused, because the address is the key")
        void addressOf_shouldBeForInvitersOnly() {
            when(permissionChecker.canInvite(tripId, userId)).thenReturn(true);
            when(shareLinkRepository.findByTripId(tripId)).thenReturn(Optional.of(link()));
            assertThat(service.addressOf(tripId, userId)).contains(BASE + "/share/tok-123");

            UUID viewer = UUID.randomUUID();
            when(permissionChecker.canInvite(tripId, viewer)).thenReturn(false);
            assertThatThrownBy(() -> service.addressOf(tripId, viewer)).isInstanceOf(ForbiddenException.class);
        }

        @Test
        @DisplayName("a trip that is not shared has no address")
        void addressOf_whenNotShared_shouldBeEmpty() {
            when(permissionChecker.canInvite(tripId, userId)).thenReturn(true);
            when(shareLinkRepository.findByTripId(tripId)).thenReturn(Optional.empty());

            assertThat(service.addressOf(tripId, userId)).isEmpty();
        }

        @Test
        @DisplayName("everyone who sees the trip may know that it is shared; nobody else is told anything")
        void isShared_shouldAnswerThoseWhoSeeTheTrip() {
            when(permissionChecker.canView(tripId, userId)).thenReturn(true);
            when(shareLinkRepository.existsByTripId(tripId)).thenReturn(true);
            assertThat(service.isShared(tripId, userId)).isTrue();

            UUID stranger = UUID.randomUUID();
            when(permissionChecker.canView(tripId, stranger)).thenReturn(false);
            assertThat(service.isShared(tripId, stranger)).isFalse();
        }

        @Test
        @DisplayName("a token opens its trip; a member who opens it is told so; anything else opens nothing")
        void open_shouldGiveTheLinkAndTheTrip() {
            ShareLink link = link();
            when(shareLinkRepository.findByToken("tok-123")).thenReturn(Optional.of(link));
            when(shareLinkRepository.findByToken("nothing")).thenReturn(Optional.empty());
            when(permissionChecker.isMember(tripId, userId)).thenReturn(true);

            assertThat(service.open("tok-123", null)).contains(new ShareLinkService.Opened(link.getId(), tripId, false));
            assertThat(service.open("tok-123", userId)).contains(new ShareLinkService.Opened(link.getId(), tripId, true));
            assertThat(service.open("nothing", userId)).isEmpty();
        }
    }
}
