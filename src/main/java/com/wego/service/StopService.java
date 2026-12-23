package com.wego.service;

import com.wego.domain.permission.PermissionChecker;
import com.wego.dto.request.StopForm;
import com.wego.dto.response.ActivityResponse;
import com.wego.dto.response.PlaceResponse;
import com.wego.util.Text;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;
import java.util.UUID;

/**
 * Saves what the route page's form says about a stop: the place it names, then the stop.
 *
 * A stop is a place on a day. The form names the place by what the search found (or by
 * what was typed), so saving a stop may make a place first; the two are saved together or
 * not at all.
 *
 * @contract
 *   - invariant: no place is made for a stop that is then refused
 */
@Service
@RequiredArgsConstructor
public class StopService {

    private final ActivityService activityService;
    private final PlaceService placeService;
    private final PermissionChecker permissionChecker;

    /**
     * Adds a stop to a day.
     *
     * @contract
     *   - pre: form has passed its checks; day is one of the trip's days
     *   - post: the stop is the last of its day, at the place the form names
     *   - throws: ForbiddenException when the person may not edit the trip; nothing is saved
     *
     * @return the stop as saved
     */
    @Transactional
    public ActivityResponse add(UUID tripId, StopForm form, int day, UUID userId) {
        permissionChecker.requireEdit(tripId, userId);
        return activityService.createActivity(tripId, form.toCreateRequest(placeOf(form), day), userId);
    }

    /**
     * Saves an edited stop.
     *
     * @contract
     *   - pre: form has passed its checks; day is one of the trip's days
     *   - post: the stop keeps its place when the form still names it (same name, address,
     *           Google place and kind); otherwise it moves to the place the form names
     *   - throws: ForbiddenException when the person may not edit the trip; nothing is saved
     *   - throws: ResourceNotFoundException when the trip has no such stop
     *
     * @return the stop as saved
     */
    @Transactional
    public ActivityResponse change(UUID tripId, UUID activityId, StopForm form, int day, UUID userId) {
        permissionChecker.requireEdit(tripId, userId);
        ActivityResponse stop = activityService.getActivity(tripId, activityId, userId);
        UUID place = samePlace(stop.getPlace(), form) ? stop.getPlace().getId() : placeOf(form);
        return activityService.updateActivity(activityId, form.toUpdateRequest(place, day), userId);
    }

    private UUID placeOf(StopForm form) {
        return placeService.findOrCreate(form.getPlaceId(), form.getPlaceName().trim(),
                Text.blankToNull(form.getAddress()), form.getLatitude(), form.getLongitude(), form.getType());
    }

    /** True when the form names the place the stop already has: nothing to find or create. */
    private static boolean samePlace(PlaceResponse place, StopForm form) {
        if (place == null || place.getId() == null) {
            return false;
        }
        return Objects.equals(place.getName(), form.getPlaceName().trim())
                && Objects.equals(Text.blankToNull(place.getAddress()), Text.blankToNull(form.getAddress()))
                && Objects.equals(Text.blankToNull(place.getGooglePlaceId()), Text.blankToNull(form.getPlaceId()))
                && StopForm.typeOf(place.getCategory()).equals(StopForm.typeOf(PlaceService.mapTypeToCategory(form.getType())));
    }
}
