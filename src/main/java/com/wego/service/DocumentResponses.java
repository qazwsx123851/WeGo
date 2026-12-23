package com.wego.service;

import com.wego.dto.response.DocumentResponse;
import com.wego.entity.Activity;
import com.wego.entity.Document;
import com.wego.entity.Place;
import com.wego.entity.User;
import com.wego.repository.ActivityRepository;
import com.wego.repository.PlaceRepository;
import com.wego.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Documents as the pages and the API show them: each with who uploaded it and the stop
 * it belongs to.
 *
 * @contract
 *   - invariant: reads only; three queries for any number of documents
 */
@Component
@RequiredArgsConstructor
class DocumentResponses {

    private final UserRepository userRepository;
    private final ActivityRepository activityRepository;
    private final PlaceRepository placeRepository;

    /** One document. */
    DocumentResponse of(Document document) {
        return of(List.of(document)).get(0);
    }

    /**
     * Batch-builds DocumentResponse DTOs from Document entities.
     * Uses batch queries to avoid N+1 problem.
     *
     * @contract
     *   - pre: documents != null
     *   - post: each response has uploader info and related activity name
     *
     * @param documents The document entities
     * @return List of document responses in same order
     */
    List<DocumentResponse> of(List<Document> documents) {
        if (documents.isEmpty()) {
            return List.of();
        }

        // Batch: collect all uploader IDs → single query
        Set<UUID> uploaderIds = documents.stream()
                .map(Document::getUploadedBy)
                .collect(Collectors.toSet());
        Map<UUID, User> userMap = userRepository.findAllById(uploaderIds).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));

        // Batch: collect all related activity IDs → single query
        Set<UUID> activityIds = documents.stream()
                .map(Document::getRelatedActivityId)
                .filter(id -> id != null)
                .collect(Collectors.toSet());
        Map<UUID, Activity> activityMap = activityIds.isEmpty()
                ? Map.of()
                : activityRepository.findAllById(activityIds).stream()
                        .collect(Collectors.toMap(Activity::getId, Function.identity()));

        // Batch: collect all place IDs from activities → single query
        Set<UUID> placeIds = activityMap.values().stream()
                .map(Activity::getPlaceId)
                .filter(id -> id != null)
                .collect(Collectors.toSet());
        Map<UUID, Place> placeMap = placeIds.isEmpty()
                ? Map.of()
                : placeRepository.findAllById(placeIds).stream()
                        .collect(Collectors.toMap(Place::getId, Function.identity()));

        return documents.stream().map(doc -> {
            DocumentResponse response = DocumentResponse.fromEntity(doc);

            // Set uploader info
            User uploader = userMap.get(doc.getUploadedBy());
            if (uploader != null) {
                response.setUploadedByName(uploader.getNickname());
                response.setUploadedByAvatarUrl(uploader.getAvatarUrl());
            }

            // Set related activity name
            if (doc.getRelatedActivityId() != null) {
                var activity = activityMap.get(doc.getRelatedActivityId());
                if (activity != null && activity.getPlaceId() != null) {
                    var place = placeMap.get(activity.getPlaceId());
                    if (place != null) {
                        response.setRelatedActivityName(place.getName());
                    }
                }
            }

            return response;
        }).collect(Collectors.toList());
    }
}
