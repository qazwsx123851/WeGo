package com.wego.service;

import com.wego.domain.permission.PermissionChecker;
import com.wego.dto.request.StopForm;
import com.wego.dto.request.UpdateActivityRequest;
import com.wego.dto.response.ActivityResponse;
import com.wego.dto.response.PlaceResponse;
import com.wego.exception.ForbiddenException;
import com.wego.testsupport.TestPermissions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class StopServiceTest {

    @Mock
    private ActivityService activityService;
    @Mock
    private PlaceService placeService;
    @Mock
    private PermissionChecker permissionChecker;
    @InjectMocks
    private StopService stopService;

    private final UUID tripId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();
    private final UUID stopId = UUID.randomUUID();
    private final UUID templeId = UUID.randomUUID();

    @BeforeEach
    void permissions() {
        TestPermissions.enforce(permissionChecker);
    }

    private static StopForm form(String name, String address, String googleId, String type) {
        StopForm form = new StopForm();
        form.setPlaceName(name);
        form.setAddress(address);
        form.setPlaceId(googleId);
        form.setType(type);
        return form;
    }

    private ActivityResponse atTheTemple() {
        return ActivityResponse.builder()
                .id(stopId).tripId(tripId).day(1)
                .place(PlaceResponse.builder().id(templeId).name("淺草寺").address("東京都台東區淺草 2-3-1")
                        .googlePlaceId("ChIJ-temple").category("tourist_attraction").build())
                .build();
    }

    @Test
    @DisplayName("add: someone who may not edit is refused before a place is made for the stop")
    void add_refused() {
        when(permissionChecker.canEdit(tripId, userId)).thenReturn(false);

        assertThatThrownBy(() -> stopService.add(tripId, form("淺草寺", null, "", "ATTRACTION"), 1, userId))
                .isInstanceOf(ForbiddenException.class);

        verifyNoInteractions(placeService, activityService);
    }

    @Test
    @DisplayName("add: the place the form names is found or made, and the stop goes to it on its day")
    void add_placeThenStop() {
        when(permissionChecker.canEdit(tripId, userId)).thenReturn(true);
        when(placeService.findOrCreate("ChIJ-temple", "淺草寺", null, 35.7, 139.8, "ATTRACTION")).thenReturn(templeId);
        StopForm form = form("  淺草寺 ", " ", "ChIJ-temple", "ATTRACTION");
        form.setLatitude(35.7);
        form.setLongitude(139.8);

        stopService.add(tripId, form, 2, userId);

        verify(activityService).createActivity(eq(tripId),
                org.mockito.ArgumentMatchers.argThat(request -> templeId.equals(request.getPlaceId()) && request.getDay() == 2),
                eq(userId));
    }

    @Test
    @DisplayName("change: the form still names the stop's place — the stop keeps it, no place is looked for")
    void change_samePlace() {
        when(permissionChecker.canEdit(tripId, userId)).thenReturn(true);
        when(activityService.getActivity(tripId, stopId, userId)).thenReturn(atTheTemple());

        stopService.change(tripId, stopId, form("淺草寺", "東京都台東區淺草 2-3-1", "ChIJ-temple", "ATTRACTION"), 3, userId);

        verify(placeService, never()).findOrCreate(any(), any(), any(), any(), any(), any());
        ArgumentCaptor<UpdateActivityRequest> request = ArgumentCaptor.forClass(UpdateActivityRequest.class);
        verify(activityService).updateActivity(eq(stopId), request.capture(), eq(userId));
        assertThat(request.getValue().getPlaceId()).isEqualTo(templeId);
        assertThat(request.getValue().getDay()).isEqualTo(3);
    }

    @Test
    @DisplayName("change: another name, address, Google place or kind is another place")
    void change_anotherPlace() {
        when(permissionChecker.canEdit(tripId, userId)).thenReturn(true);
        when(activityService.getActivity(tripId, stopId, userId)).thenReturn(atTheTemple());
        UUID gate = UUID.randomUUID();
        when(placeService.findOrCreate(any(), any(), any(), any(), any(), any())).thenReturn(gate);

        stopService.change(tripId, stopId, form("淺草寺 雷門", "東京都台東區淺草 2-3-1", "ChIJ-temple", "ATTRACTION"), 1, userId);
        stopService.change(tripId, stopId, form("淺草寺", "別的地址", "ChIJ-temple", "ATTRACTION"), 1, userId);
        stopService.change(tripId, stopId, form("淺草寺", "東京都台東區淺草 2-3-1", "", "ATTRACTION"), 1, userId);
        stopService.change(tripId, stopId, form("淺草寺", "東京都台東區淺草 2-3-1", "ChIJ-temple", "RESTAURANT"), 1, userId);

        verify(placeService, org.mockito.Mockito.times(4)).findOrCreate(any(), any(), any(), any(), any(), any());
        ArgumentCaptor<UpdateActivityRequest> request = ArgumentCaptor.forClass(UpdateActivityRequest.class);
        verify(activityService, org.mockito.Mockito.times(4)).updateActivity(eq(stopId), request.capture(), eq(userId));
        assertThat(request.getAllValues()).allSatisfy(sent -> assertThat(sent.getPlaceId()).isEqualTo(gate));
    }

    @Test
    @DisplayName("change: someone who may not edit is refused before anything is read or made")
    void change_refused() {
        when(permissionChecker.canEdit(tripId, userId)).thenReturn(false);

        assertThatThrownBy(() -> stopService.change(tripId, stopId, form("淺草寺", null, "", "ATTRACTION"), 1, userId))
                .isInstanceOf(ForbiddenException.class);

        verifyNoInteractions(placeService, activityService);
    }
}
