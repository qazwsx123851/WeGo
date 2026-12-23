package com.wego.service;

import com.wego.domain.TripConstants;
import com.wego.entity.GhostMember;
import com.wego.entity.User;
import com.wego.repository.GhostMemberRepository;
import com.wego.repository.UserRepository;
import com.wego.service.ParticipantResolver.ParticipantInfo;
import com.wego.testsupport.TestUsers;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("ParticipantResolver: who an id in an expense is")
class ParticipantResolverTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private GhostMemberRepository ghostMemberRepository;

    @InjectMocks
    private ParticipantResolver resolver;

    private final UUID userId = UUID.randomUUID();
    private final UUID ghostId = UUID.randomUUID();
    private final UUID strangerId = UUID.randomUUID();

    private User mika() {
        User user = TestUsers.user(userId, "美香");
        user.setAvatarUrl("https://files.example/mika.png");
        return user;
    }

    private GhostMember grandma() {
        return GhostMember.builder().id(ghostId).tripId(UUID.randomUUID()).displayName("阿嬤").build();
    }

    @Test
    @DisplayName("someone with an account - their name and picture")
    void user() {
        when(userRepository.findAllById(Set.of(userId))).thenReturn(List.of(mika()));

        assertThat(resolver.resolveAll(Set.of(userId)))
                .containsExactly(Map.entry(userId, new ParticipantInfo(userId, "美香", "https://files.example/mika.png", false)));
        // everyone was found among the users: the ghosts are not asked
        verifyNoInteractions(ghostMemberRepository);
    }

    @Test
    @DisplayName("someone added by name only - that name, no picture, marked as such; only the ids not found among the users are looked up")
    void ghost() {
        when(userRepository.findAllById(Set.of(userId, ghostId))).thenReturn(List.of(mika()));
        when(ghostMemberRepository.findAllById(Set.of(ghostId))).thenReturn(List.of(grandma()));

        Map<UUID, ParticipantInfo> people = resolver.resolveAll(Set.of(userId, ghostId));

        assertThat(people).hasSize(2);
        assertThat(people.get(ghostId)).isEqualTo(new ParticipantInfo(ghostId, "阿嬤", null, true));
        assertThat(people.get(userId).isGhost()).isFalse();
        verify(ghostMemberRepository).findAllById(Set.of(ghostId));
    }

    @Test
    @DisplayName("an id that is nobody's (the account is gone) - still an entry, under the name for an unknown person")
    void unknown() {
        when(userRepository.findAllById(any())).thenReturn(List.of());
        when(ghostMemberRepository.findAllById(any())).thenReturn(List.of());

        assertThat(resolver.resolveAll(Set.of(strangerId)))
                .containsExactly(Map.entry(strangerId,
                        new ParticipantInfo(strangerId, TripConstants.UNKNOWN_USER_NAME, null, false)));
        assertThat(resolver.resolve(strangerId).nickname()).isEqualTo(TripConstants.UNKNOWN_USER_NAME);
    }

    @Test
    @DisplayName("nobody asked for - nobody, and nothing is looked up")
    void nobody() {
        assertThat(resolver.resolveAll(Set.of())).isEmpty();
        assertThat(resolver.resolveAll(null)).isEmpty();
        verifyNoInteractions(userRepository, ghostMemberRepository);
    }
}
