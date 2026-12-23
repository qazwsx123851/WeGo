package com.wego.repository;

import com.wego.entity.PersonalExpense;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("fast")
@DataJpaTest
@ActiveProfiles("test")
@DisplayName("PersonalExpenseRepository")
class PersonalExpenseRepositoryTest {

    @Autowired
    private PersonalExpenseRepository personalExpenseRepository;

    @Autowired
    private EntityManager entityManager;

    private final UUID ming = UUID.randomUUID();
    private final UUID mika = UUID.randomUUID();

    private PersonalExpense spend(UUID who, UUID tripId) {
        return personalExpenseRepository.save(PersonalExpense.builder().userId(who).tripId(tripId)
                .description("伴手禮").amount(new BigDecimal("300")).build());
    }

    @Test
    @DisplayName("deleting a trip's personal expenses takes everyone's in that trip and leaves other trips alone")
    void deleteByTrip() {
        UUID tokyo = UUID.randomUUID();
        UUID seoul = UUID.randomUUID();
        spend(ming, tokyo);
        spend(mika, tokyo);
        PersonalExpense elsewhere = spend(ming, seoul);

        personalExpenseRepository.deleteByTripId(tokyo);
        entityManager.flush();
        entityManager.clear();

        assertThat(personalExpenseRepository.findAll()).extracting(PersonalExpense::getId)
                .containsExactly(elsewhere.getId());
    }
}
