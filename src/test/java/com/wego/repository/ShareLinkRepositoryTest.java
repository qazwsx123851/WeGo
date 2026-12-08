package com.wego.repository;

import com.wego.entity.ShareLink;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Integration tests for ShareLinkRepository.
 */
@Tag("fast")
@DataJpaTest
@ActiveProfiles("test")
@DisplayName("ShareLinkRepository Integration Tests")
class ShareLinkRepositoryTest {

    @Autowired
    private ShareLinkRepository shareLinkRepository;

    private UUID tripId;
    private ShareLink link;

    @BeforeEach
    void setUp() {
        shareLinkRepository.deleteAll();
        tripId = UUID.randomUUID();
        link = shareLinkRepository.saveAndFlush(ShareLink.builder().tripId(tripId).createdBy(UUID.randomUUID()).build());
    }

    @Test
    @DisplayName("a link is found by its token and by its trip")
    void find_shouldReturnTheLink() {
        assertThat(shareLinkRepository.findByToken(link.getToken())).contains(link);
        assertThat(shareLinkRepository.findByTripId(tripId)).contains(link);
        assertThat(shareLinkRepository.existsByTripId(tripId)).isTrue();

        assertThat(shareLinkRepository.findByToken("not-a-token")).isEmpty();
        assertThat(shareLinkRepository.findByTripId(UUID.randomUUID())).isEmpty();
        assertThat(shareLinkRepository.existsByTripId(UUID.randomUUID())).isFalse();
    }

    @Test
    @DisplayName("a link is the link of its own trip only")
    void existsByIdAndTripId_shouldMatchBoth() {
        assertThat(shareLinkRepository.existsByIdAndTripId(link.getId(), tripId)).isTrue();
        assertThat(shareLinkRepository.existsByIdAndTripId(link.getId(), UUID.randomUUID())).isFalse();
        assertThat(shareLinkRepository.existsByIdAndTripId(UUID.randomUUID(), tripId)).isFalse();
    }

    @Test
    @DisplayName("a trip has one link at most")
    void save_secondLinkForATrip_shouldBeRefused() {
        ShareLink second = ShareLink.builder().tripId(tripId).createdBy(UUID.randomUUID()).build();

        assertThatThrownBy(() -> shareLinkRepository.saveAndFlush(second))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("deleting a trip's link leaves the other trips' alone")
    void deleteByTripId_shouldDeleteOnlyThatTrip() {
        UUID other = UUID.randomUUID();
        shareLinkRepository.saveAndFlush(ShareLink.builder().tripId(other).createdBy(UUID.randomUUID()).build());

        shareLinkRepository.deleteByTripId(tripId);
        shareLinkRepository.flush();

        assertThat(shareLinkRepository.existsByTripId(tripId)).isFalse();
        assertThat(shareLinkRepository.existsByTripId(other)).isTrue();
    }
}
