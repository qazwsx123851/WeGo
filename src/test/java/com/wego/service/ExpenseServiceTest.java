package com.wego.service;

import com.wego.testsupport.TestPermissions;
import com.wego.domain.permission.PermissionChecker;
import com.wego.dto.request.CreateExpenseRequest;
import com.wego.dto.request.UpdateExpenseRequest;
import com.wego.dto.response.ExpenseResponse;
import com.wego.entity.Expense;
import com.wego.entity.ExpenseSplit;
import com.wego.entity.Role;
import com.wego.entity.SplitType;
import com.wego.entity.Trip;
import com.wego.entity.TripMember;
import com.wego.entity.User;
import com.wego.exception.ForbiddenException;
import com.wego.exception.ResourceNotFoundException;
import com.wego.exception.ValidationException;
import com.wego.repository.ExpenseRepository;
import com.wego.repository.ExpenseSplitRepository;
import com.wego.repository.GhostMemberRepository;
import com.wego.repository.TripMemberRepository;
import com.wego.repository.TripRepository;
import com.wego.repository.UserRepository;
import com.wego.testsupport.TestUsers;
import org.springframework.context.ApplicationEventPublisher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for ExpenseService.
 *
 * @contract
 *   - Tests follow TDD methodology
 *   - Covers all public methods
 *   - Tests edge cases and error scenarios
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ExpenseServiceTest {

    @Mock
    private ExpenseRepository expenseRepository;

    @Mock
    private ExpenseSplitRepository expenseSplitRepository;

    @Mock
    private ExchangeRateService exchangeRateService;

    @Mock
    private TripRepository tripRepository;

    @Mock
    private TripMemberRepository tripMemberRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private GhostMemberRepository ghostMemberRepository;

    @Mock
    private ParticipantResolver participantResolver;

    @Mock
    private PermissionChecker permissionChecker;

    @Mock
    private TripMoneyCaches tripMoneyCaches;

    @Mock
    private ApplicationEventPublisher events;

    @InjectMocks
    private ExpenseService expenseService;

    private UUID tripId;
    private UUID userId;
    private UUID expenseId;
    private UUID splitId;
    private User testUser;
    private User testUser2;
    private Trip testTrip;
    private Expense testExpense;

    @BeforeEach
    void setUp() {
        TestPermissions.enforce(permissionChecker);
        tripId = UUID.randomUUID();
        userId = UUID.randomUUID();
        expenseId = UUID.randomUUID();
        splitId = UUID.randomUUID();

        testUser = TestUsers.user(userId, "Test User");

        testUser2 = TestUsers.user(UUID.randomUUID(), "Test User 2");

        testTrip = Trip.builder()
                .id(tripId)
                .title("Test Trip")
                .startDate(LocalDate.now())
                .endDate(LocalDate.now().plusDays(7))
                .baseCurrency("TWD")
                .ownerId(userId)
                .build();

        testExpense = Expense.builder()
                .id(expenseId)
                .tripId(tripId)
                .description("Test Expense")
                .amount(new BigDecimal("1000"))
                .currency("TWD")
                .paidBy(userId)
                .splitType(SplitType.EQUAL)
                .createdBy(userId)
                .build();

        // Default stubs for new dependencies
        when(ghostMemberRepository.findByTripIdAndMergedToUserIdIsNull(any())).thenReturn(List.of());
        when(participantResolver.resolveAll(any())).thenAnswer(invocation -> {
            Set<UUID> ids = invocation.getArgument(0);
            Map<UUID, ParticipantResolver.ParticipantInfo> map = new java.util.HashMap<>();
            if (ids.contains(userId)) {
                map.put(userId, new ParticipantResolver.ParticipantInfo(userId, "Test User", null, false));
            }
            if (ids.contains(testUser2.getId())) {
                map.put(testUser2.getId(), new ParticipantResolver.ParticipantInfo(testUser2.getId(), "Test User 2", null, false));
            }
            return map;
        });
    }

    @Nested
    @DisplayName("createExpense")
    class CreateExpenseTests {

        @Test
        @DisplayName("should create expense with equal split when valid input")
        void createExpense_withValidInput_shouldReturnCreatedExpense() {
            // Given
            CreateExpenseRequest request = CreateExpenseRequest.builder()
                    .description("Dinner")
                    .amount(new BigDecimal("1000"))
                    .currency("TWD")
                    .paidBy(userId)
                    .splitType(SplitType.EQUAL)
                    .category("Food")
                    .expenseDate(LocalDate.now())
                    .build();

            TripMember member1 = TripMember.builder()
                    .tripId(tripId)
                    .userId(userId)
                    .role(Role.OWNER)
                    .build();
            TripMember member2 = TripMember.builder()
                    .tripId(tripId)
                    .userId(testUser2.getId())
                    .role(Role.EDITOR)
                    .build();

            when(permissionChecker.canEdit(tripId, userId)).thenReturn(true);
            when(tripRepository.findById(tripId)).thenReturn(Optional.of(testTrip));
            when(tripMemberRepository.findByTripId(tripId)).thenReturn(Arrays.asList(member1, member2));
            when(expenseRepository.save(any(Expense.class))).thenAnswer(invocation -> {
                Expense expense = invocation.getArgument(0);
                expense.setId(expenseId);
                return expense;
            });
            when(expenseSplitRepository.saveAll(any())).thenAnswer(invocation -> invocation.getArgument(0));
            when(expenseSplitRepository.findByExpenseId(expenseId)).thenReturn(Collections.emptyList());
            when(userRepository.findAllById(any())).thenReturn(List.of(testUser, testUser2));

            // When
            ExpenseResponse response = expenseService.createExpense(tripId, request, userId);

            // Then
            assertThat(response).isNotNull();
            assertThat(response.getDescription()).isEqualTo("Dinner");
            assertThat(response.getAmount()).isEqualByComparingTo(new BigDecimal("1000"));
            assertThat(response.getPaidBy()).isEqualTo(userId);
            assertThat(response.getPaidByName()).isEqualTo("Test User");

            verify(expenseRepository).save(any(Expense.class));
            verify(expenseSplitRepository).saveAll(any());
            verify(tripMoneyCaches).evict(tripId);
            Announced.changed(events, tripId, TripArea.EXPENSES);
        }

        @Test
        @DisplayName("should throw ForbiddenException when user has no edit permission")
        void createExpense_withNoPermission_shouldThrowForbiddenException() {
            // Given
            CreateExpenseRequest request = CreateExpenseRequest.builder()
                    .description("Dinner")
                    .amount(new BigDecimal("1000"))
                    .paidBy(userId)
                    .splitType(SplitType.EQUAL)
                    .build();

            when(permissionChecker.canEdit(tripId, userId)).thenReturn(false);

            // When & Then
            assertThatThrownBy(() -> expenseService.createExpense(tripId, request, userId))
                    .isInstanceOf(ForbiddenException.class)
                    .hasMessage("你沒有權限修改這個行程。");
            Announced.nothing(events);
        }

        @Test
        @DisplayName("should throw ResourceNotFoundException when trip not found")
        void createExpense_withNonExistentTrip_shouldThrowResourceNotFoundException() {
            // Given
            CreateExpenseRequest request = CreateExpenseRequest.builder()
                    .description("Dinner")
                    .amount(new BigDecimal("1000"))
                    .paidBy(userId)
                    .splitType(SplitType.EQUAL)
                    .build();

            when(permissionChecker.canEdit(tripId, userId)).thenReturn(true);
            when(tripRepository.findById(tripId)).thenReturn(Optional.empty());

            // When & Then
            assertThatThrownBy(() -> expenseService.createExpense(tripId, request, userId))
                    .isInstanceOf(ResourceNotFoundException.class)
                    .hasMessageContaining("Trip");
        }

        @Test
        @DisplayName("should create expense with custom splits")
        void createExpense_withCustomSplits_shouldCreateCorrectSplits() {
            // Given
            CreateExpenseRequest.SplitRequest split1 = CreateExpenseRequest.SplitRequest.builder()
                    .userId(userId)
                    .amount(new BigDecimal("600"))
                    .build();
            CreateExpenseRequest.SplitRequest split2 = CreateExpenseRequest.SplitRequest.builder()
                    .userId(testUser2.getId())
                    .amount(new BigDecimal("400"))
                    .build();

            CreateExpenseRequest request = CreateExpenseRequest.builder()
                    .description("Dinner")
                    .amount(new BigDecimal("1000"))
                    .currency("TWD")
                    .paidBy(userId)
                    .splitType(SplitType.CUSTOM)
                    .splits(Arrays.asList(split1, split2))
                    .build();

            TripMember member1 = TripMember.builder()
                    .tripId(tripId)
                    .userId(userId)
                    .role(Role.OWNER)
                    .build();
            TripMember member2 = TripMember.builder()
                    .tripId(tripId)
                    .userId(testUser2.getId())
                    .role(Role.EDITOR)
                    .build();

            when(permissionChecker.canEdit(tripId, userId)).thenReturn(true);
            when(tripRepository.findById(tripId)).thenReturn(Optional.of(testTrip));
            when(tripMemberRepository.findByTripId(tripId)).thenReturn(Arrays.asList(member1, member2));
            when(userRepository.findById(userId)).thenReturn(Optional.of(testUser));
            when(expenseRepository.save(any(Expense.class))).thenAnswer(invocation -> {
                Expense expense = invocation.getArgument(0);
                expense.setId(expenseId);
                return expense;
            });
            when(expenseSplitRepository.saveAll(any())).thenAnswer(invocation -> invocation.getArgument(0));
            when(expenseSplitRepository.findByExpenseId(expenseId)).thenReturn(Collections.emptyList());
            when(userRepository.findAllById(any())).thenReturn(List.of());

            // When
            ExpenseResponse response = expenseService.createExpense(tripId, request, userId);

            // Then
            assertThat(response).isNotNull();
            assertThat(response.getSplitType()).isEqualTo(SplitType.CUSTOM);

            ArgumentCaptor<List<ExpenseSplit>> splitsCaptor = ArgumentCaptor.forClass(List.class);
            verify(expenseSplitRepository).saveAll(splitsCaptor.capture());

            List<ExpenseSplit> savedSplits = splitsCaptor.getValue();
            assertThat(savedSplits).hasSize(2);
        }

        @Test
        @DisplayName("amounts that do not add up to the expense - refused, and nothing is saved")
        void createExpense_withInvalidCustomSplits_isRefusedBeforeAnythingIsSaved() {
            // Given
            CreateExpenseRequest.SplitRequest split1 = CreateExpenseRequest.SplitRequest.builder()
                    .userId(userId)
                    .amount(new BigDecimal("500"))
                    .build();
            CreateExpenseRequest.SplitRequest split2 = CreateExpenseRequest.SplitRequest.builder()
                    .userId(testUser2.getId())
                    .amount(new BigDecimal("300"))
                    .build();

            CreateExpenseRequest request = CreateExpenseRequest.builder()
                    .description("Dinner")
                    .amount(new BigDecimal("1000"))
                    .paidBy(userId)
                    .splitType(SplitType.CUSTOM)
                    .splits(Arrays.asList(split1, split2))
                    .build();

            TripMember member1 = TripMember.builder()
                    .tripId(tripId).userId(userId).role(Role.OWNER).build();
            TripMember member2 = TripMember.builder()
                    .tripId(tripId).userId(testUser2.getId()).role(Role.EDITOR).build();

            when(permissionChecker.canEdit(tripId, userId)).thenReturn(true);
            when(tripRepository.findById(tripId)).thenReturn(Optional.of(testTrip));
            when(tripMemberRepository.findByTripId(tripId)).thenReturn(Arrays.asList(member1, member2));

            // When & Then
            assertThatThrownBy(() -> expenseService.createExpense(tripId, request, userId))
                    .isInstanceOfSatisfying(ValidationException.class,
                            e -> assertThat(e.getErrorCode()).isEqualTo("SPLIT_AMOUNT_MISMATCH"));
            verify(expenseRepository, never()).save(any());
            verify(expenseSplitRepository, never()).saveAll(any());
        }

        @Test
        @DisplayName("by shares, 100 in three - 33.34, 33.33, 33.33: the shares add up to the expense")
        void createExpense_byShares_addsUp() {
            UUID third = UUID.randomUUID();
            CreateExpenseRequest request = CreateExpenseRequest.builder()
                    .description("Taxi")
                    .amount(new BigDecimal("100"))
                    .paidBy(userId)
                    .splitType(SplitType.SHARES)
                    .splits(List.of(
                            CreateExpenseRequest.SplitRequest.builder().userId(userId).shares(1).build(),
                            CreateExpenseRequest.SplitRequest.builder().userId(testUser2.getId()).shares(1).build(),
                            CreateExpenseRequest.SplitRequest.builder().userId(third).shares(1).build()))
                    .build();
            when(permissionChecker.canEdit(tripId, userId)).thenReturn(true);
            when(tripRepository.findById(tripId)).thenReturn(Optional.of(testTrip));
            when(tripMemberRepository.findByTripId(tripId)).thenReturn(List.of(
                    TripMember.builder().tripId(tripId).userId(userId).role(Role.OWNER).build(),
                    TripMember.builder().tripId(tripId).userId(testUser2.getId()).role(Role.EDITOR).build(),
                    TripMember.builder().tripId(tripId).userId(third).role(Role.EDITOR).build()));
            when(expenseRepository.save(any(Expense.class))).thenAnswer(invocation -> invocation.getArgument(0));

            expenseService.createExpense(tripId, request, userId);

            @SuppressWarnings("unchecked")
            ArgumentCaptor<List<ExpenseSplit>> saved = ArgumentCaptor.forClass(List.class);
            verify(expenseSplitRepository).saveAll(saved.capture());
            assertThat(saved.getValue()).extracting(split -> split.getAmount().toPlainString())
                    .containsExactly("33.34", "33.33", "33.33");
        }
    }

    @Nested
    @DisplayName("getExpense")
    class GetExpenseTests {

        @Test
        @DisplayName("the expense of the trip the address names")
        void ofThisTrip() {
            when(expenseRepository.findById(expenseId)).thenReturn(Optional.of(testExpense));
            when(permissionChecker.canView(tripId, userId)).thenReturn(true);

            assertThat(expenseService.getExpense(tripId, expenseId, userId).getId()).isEqualTo(expenseId);
        }

        @Test
        @DisplayName("an expense of another trip is answered like one that is not there, whoever asks")
        void ofAnotherTrip() {
            when(expenseRepository.findById(expenseId)).thenReturn(Optional.of(testExpense));
            UUID another = UUID.randomUUID();

            assertThatThrownBy(() -> expenseService.getExpense(another, expenseId, userId))
                    .isInstanceOf(ResourceNotFoundException.class);
            verify(permissionChecker, never()).requireView(any(), any());
        }

        @Test
        @DisplayName("someone who may not see the trip is refused")
        void notAllowed() {
            when(expenseRepository.findById(expenseId)).thenReturn(Optional.of(testExpense));
            when(permissionChecker.canView(tripId, userId)).thenReturn(false);

            assertThatThrownBy(() -> expenseService.getExpense(tripId, expenseId, userId))
                    .isInstanceOf(ForbiddenException.class);
        }
    }

    @Nested
    @DisplayName("getExpensesByTrip")
    class GetExpensesByTripTests {

        @Test
        @DisplayName("should return expenses for trip when user has view permission")
        void getExpensesByTrip_withValidPermission_shouldReturnExpenses() {
            // Given
            ExpenseSplit split = ExpenseSplit.builder()
                    .id(splitId)
                    .expenseId(expenseId)
                    .userId(userId)
                    .amount(new BigDecimal("500"))
                    .isSettled(false)
                    .build();

            when(permissionChecker.canView(tripId, userId)).thenReturn(true);
            when(expenseRepository.findByTripIdOrderByCreatedAtDesc(tripId))
                    .thenReturn(Collections.singletonList(testExpense));
            when(expenseSplitRepository.findByTripId(tripId))
                    .thenReturn(Collections.singletonList(split));
            when(expenseSplitRepository.findByExpenseId(expenseId))
                    .thenReturn(Collections.singletonList(split));
            when(userRepository.findById(userId)).thenReturn(Optional.of(testUser));
            when(userRepository.findAllById(any())).thenReturn(List.of(testUser));

            // When
            List<ExpenseResponse> responses = expenseService.getExpensesByTrip(tripId, userId);

            // Then
            assertThat(responses).hasSize(1);
            assertThat(responses.get(0).getDescription()).isEqualTo("Test Expense");
            assertThat(responses.get(0).getPaidByName()).isEqualTo("Test User");
        }

        @Test
        @DisplayName("should throw ForbiddenException when user has no view permission")
        void getExpensesByTrip_withNoPermission_shouldThrowForbiddenException() {
            // Given
            when(permissionChecker.canView(tripId, userId)).thenReturn(false);

            // When & Then
            assertThatThrownBy(() -> expenseService.getExpensesByTrip(tripId, userId))
                    .isInstanceOf(ForbiddenException.class);
        }

        @Test
        @DisplayName("should return empty list when no expenses exist")
        void getExpensesByTrip_withNoExpenses_shouldReturnEmptyList() {
            // Given
            when(permissionChecker.canView(tripId, userId)).thenReturn(true);
            when(expenseRepository.findByTripIdOrderByCreatedAtDesc(tripId))
                    .thenReturn(Collections.emptyList());

            // When
            List<ExpenseResponse> responses = expenseService.getExpensesByTrip(tripId, userId);

            // Then
            assertThat(responses).isEmpty();
        }
    }

    @Nested
    @DisplayName("the rate of an expense in another currency")
    class FixedRateTests {

        private Expense saved;

        @BeforeEach
        void aTrip() {
            when(permissionChecker.canEdit(tripId, userId)).thenReturn(true);
            when(tripRepository.findById(tripId)).thenReturn(Optional.of(testTrip));
            when(tripMemberRepository.findByTripId(tripId)).thenReturn(List.of(
                    TripMember.builder().tripId(tripId).userId(userId).role(Role.OWNER).build()));
            when(expenseRepository.save(any(Expense.class))).thenAnswer(invocation -> {
                saved = invocation.getArgument(0);
                if (saved.getId() == null) {
                    saved.setId(expenseId);
                }
                return saved;
            });
            when(expenseSplitRepository.saveAll(any())).thenAnswer(invocation -> invocation.getArgument(0));
            when(expenseSplitRepository.findByExpenseId(expenseId)).thenReturn(Collections.emptyList());
            when(userRepository.findAllById(any())).thenReturn(List.of(testUser));
        }

        private CreateExpenseRequest spending(String currency) {
            return CreateExpenseRequest.builder().description("壽司").amount(new BigDecimal("9000")).currency(currency)
                    .paidBy(userId).splitType(SplitType.EQUAL).build();
        }

        @Test
        @DisplayName("recorded in another currency than the trip's: today's rate is fixed on it")
        void create_foreign() {
            when(exchangeRateService.rateToFix("JPY", "TWD")).thenReturn(new BigDecimal("0.215000"));

            expenseService.createExpense(tripId, spending("JPY"), userId);

            assertThat(saved.getCurrency()).isEqualTo("JPY");
            assertThat(saved.getExchangeRate()).isEqualByComparingTo("0.215");
        }

        @Test
        @DisplayName("recorded in the trip's currency, or without one: no rate")
        void create_own() {
            expenseService.createExpense(tripId, spending("TWD"), userId);
            assertThat(saved.getExchangeRate()).isNull();

            expenseService.createExpense(tripId, spending(null), userId);
            assertThat(saved.getCurrency()).isEqualTo("TWD");
            assertThat(saved.getExchangeRate()).isNull();
        }

        @Test
        @DisplayName("no rate to be had now: the expense is recorded all the same, without one")
        void create_noRate() {
            when(exchangeRateService.rateToFix("JPY", "TWD")).thenReturn(null);

            expenseService.createExpense(tripId, spending("JPY"), userId);

            assertThat(saved.getCurrency()).isEqualTo("JPY");
            assertThat(saved.getExchangeRate()).isNull();
        }

        @Test
        @DisplayName("changing the amount keeps the rate; changing the currency fixes a new one, or none for the trip's own")
        void update() {
            Expense sushi = Expense.builder().id(expenseId).tripId(tripId).description("壽司").amount(new BigDecimal("9000"))
                    .currency("JPY").exchangeRate(new BigDecimal("0.215000")).paidBy(userId).splitType(SplitType.EQUAL)
                    .createdBy(userId).build();
            when(expenseRepository.findById(expenseId)).thenReturn(Optional.of(sushi));

            expenseService.updateExpense(expenseId, UpdateExpenseRequest.builder().amount(new BigDecimal("9900")).currency("JPY").build(), userId);
            assertThat(sushi.getExchangeRate()).isEqualByComparingTo("0.215");
            verify(exchangeRateService, never()).rateToFix(any(), any());

            when(exchangeRateService.rateToFix("USD", "TWD")).thenReturn(new BigDecimal("32.100000"));
            expenseService.updateExpense(expenseId, UpdateExpenseRequest.builder().currency("USD").build(), userId);
            assertThat(sushi.getCurrency()).isEqualTo("USD");
            assertThat(sushi.getExchangeRate()).isEqualByComparingTo("32.1");

            expenseService.updateExpense(expenseId, UpdateExpenseRequest.builder().currency("TWD").build(), userId);
            assertThat(sushi.getCurrency()).isEqualTo("TWD");
            assertThat(sushi.getExchangeRate()).isNull();
        }
    }

    @Nested
    @DisplayName("updateExpense")
    class UpdateExpenseTests {

        @Test
        @DisplayName("should update expense when user has edit permission")
        void updateExpense_withValidInput_shouldReturnUpdatedExpense() {
            // Given
            UpdateExpenseRequest request = UpdateExpenseRequest.builder()
                    .description("Updated Dinner")
                    .amount(new BigDecimal("1500"))
                    .build();

            when(expenseRepository.findById(expenseId)).thenReturn(Optional.of(testExpense));
            when(permissionChecker.canEdit(tripId, userId)).thenReturn(true);
            when(tripRepository.findById(tripId)).thenReturn(Optional.of(testTrip));
            when(expenseRepository.save(any(Expense.class))).thenAnswer(invocation -> invocation.getArgument(0));
            when(expenseSplitRepository.findByExpenseId(expenseId)).thenReturn(Collections.emptyList());
            when(userRepository.findById(userId)).thenReturn(Optional.of(testUser));
            when(tripMemberRepository.findByTripId(tripId)).thenReturn(Collections.emptyList());
            when(userRepository.findAllById(any())).thenReturn(List.of());

            // When
            ExpenseResponse response = expenseService.updateExpense(expenseId, request, userId);

            // Then
            assertThat(response).isNotNull();
            assertThat(response.getDescription()).isEqualTo("Updated Dinner");
            assertThat(response.getAmount()).isEqualByComparingTo(new BigDecimal("1500"));
            verify(tripMoneyCaches).evict(tripId);
            Announced.changed(events, tripId, TripArea.EXPENSES);
        }

        @Test
        @DisplayName("should throw ResourceNotFoundException when expense not found")
        void updateExpense_withNonExistentExpense_shouldThrowResourceNotFoundException() {
            // Given
            UpdateExpenseRequest request = UpdateExpenseRequest.builder()
                    .description("Updated")
                    .build();

            when(expenseRepository.findById(expenseId)).thenReturn(Optional.empty());

            // When & Then
            assertThatThrownBy(() -> expenseService.updateExpense(expenseId, request, userId))
                    .isInstanceOf(ResourceNotFoundException.class)
                    .hasMessageContaining("Expense");
        }

        @Test
        @DisplayName("should throw ForbiddenException when user has no edit permission")
        void updateExpense_withNoPermission_shouldThrowForbiddenException() {
            // Given
            UpdateExpenseRequest request = UpdateExpenseRequest.builder()
                    .description("Updated")
                    .build();

            when(expenseRepository.findById(expenseId)).thenReturn(Optional.of(testExpense));
            when(permissionChecker.canEdit(tripId, userId)).thenReturn(false);

            // When & Then
            assertThatThrownBy(() -> expenseService.updateExpense(expenseId, request, userId))
                    .isInstanceOf(ForbiddenException.class);
            Announced.nothing(events);
        }

        @Test
        @DisplayName("should only update provided fields")
        void updateExpense_withPartialUpdate_shouldOnlyUpdateProvidedFields() {
            // Given
            UpdateExpenseRequest request = UpdateExpenseRequest.builder()
                    .category("Restaurant")
                    .build();

            when(expenseRepository.findById(expenseId)).thenReturn(Optional.of(testExpense));
            when(permissionChecker.canEdit(tripId, userId)).thenReturn(true);
            when(tripRepository.findById(tripId)).thenReturn(Optional.of(testTrip));
            when(expenseRepository.save(any(Expense.class))).thenAnswer(invocation -> invocation.getArgument(0));
            when(expenseSplitRepository.findByExpenseId(expenseId)).thenReturn(Collections.emptyList());
            when(userRepository.findById(userId)).thenReturn(Optional.of(testUser));
            when(tripMemberRepository.findByTripId(tripId)).thenReturn(Collections.emptyList());
            when(userRepository.findAllById(any())).thenReturn(List.of());

            // When
            ExpenseResponse response = expenseService.updateExpense(expenseId, request, userId);

            // Then
            assertThat(response.getDescription()).isEqualTo("Test Expense"); // unchanged
            assertThat(response.getAmount()).isEqualByComparingTo(new BigDecimal("1000")); // unchanged
            assertThat(response.getCategory()).isEqualTo("Restaurant"); // updated
        }
    }

    /**
     * When an edit works the shares out again, and when it leaves them alone (a share that
     * was paid back is forgotten whenever they are worked out again).
     */
    @Nested
    @DisplayName("updateExpense: the shares")
    class UpdateExpenseSplitTests {

        private UUID otherId;

        @BeforeEach
        void aTripOfTwo() {
            otherId = testUser2.getId();
            when(expenseRepository.findById(expenseId)).thenReturn(Optional.of(testExpense));
            when(permissionChecker.canEdit(tripId, userId)).thenReturn(true);
            when(expenseRepository.save(any(Expense.class))).thenAnswer(invocation -> invocation.getArgument(0));
            when(tripMemberRepository.findByTripId(tripId)).thenReturn(List.of(
                    TripMember.builder().tripId(tripId).userId(userId).role(Role.OWNER).build(),
                    TripMember.builder().tripId(tripId).userId(otherId).role(Role.EDITOR).build()));
            when(expenseSplitRepository.findByExpenseId(expenseId)).thenReturn(List.of(
                    ExpenseSplit.builder().expenseId(expenseId).userId(userId).amount(new BigDecimal("500")).build(),
                    ExpenseSplit.builder().expenseId(expenseId).userId(otherId).amount(new BigDecimal("500")).build()));
        }

        @SuppressWarnings("unchecked")
        private List<ExpenseSplit> savedSplits() {
            ArgumentCaptor<List<ExpenseSplit>> saved = ArgumentCaptor.forClass(List.class);
            verify(expenseSplitRepository).saveAll(saved.capture());
            return saved.getValue();
        }

        private CreateExpenseRequest.SplitRequest of(UUID person) {
            return CreateExpenseRequest.SplitRequest.builder().userId(person).build();
        }

        @Test
        @DisplayName("neither an amount nor shares - the shares are left alone")
        void update_wordsOnly_leavesTheShares() {
            expenseService.updateExpense(expenseId, UpdateExpenseRequest.builder()
                    .description("改了名字").category("FOOD").note("").build(), userId);

            verify(expenseSplitRepository, never()).deleteByExpenseId(any());
            verify(expenseSplitRepository, never()).saveAll(any());
        }

        @Test
        @DisplayName("equally, shares without an amount - shared again among the people named")
        void update_equal_newPeople() {
            expenseService.updateExpense(expenseId, UpdateExpenseRequest.builder()
                    .splitType(SplitType.EQUAL).splits(List.of(of(otherId))).build(), userId);

            verify(expenseSplitRepository).deleteByExpenseId(expenseId);
            List<ExpenseSplit> splits = savedSplits();
            assertThat(splits).extracting(ExpenseSplit::getUserId).containsExactly(otherId);
            assertThat(splits.get(0).getAmount()).isEqualByComparingTo("1000");
        }

        @Test
        @DisplayName("equally, an amount without shares - shared again among the people who share it now")
        void update_equal_newAmount() {
            expenseService.updateExpense(expenseId, UpdateExpenseRequest.builder().amount(new BigDecimal("3000")).build(), userId);

            List<ExpenseSplit> splits = savedSplits();
            assertThat(splits).extracting(ExpenseSplit::getUserId).containsExactly(userId, otherId);
            assertThat(splits).extracting(ExpenseSplit::getAmount).allSatisfy(
                    amount -> assertThat((BigDecimal) amount).isEqualByComparingTo("1500"));
        }

        @Test
        @DisplayName("equally, an amount and shares - the new amount among the people named")
        void update_equal_newAmountAndPeople() {
            expenseService.updateExpense(expenseId, UpdateExpenseRequest.builder()
                    .amount(new BigDecimal("900")).splitType(SplitType.EQUAL).splits(List.of(of(userId))).build(), userId);

            List<ExpenseSplit> splits = savedSplits();
            assertThat(splits).extracting(ExpenseSplit::getUserId).containsExactly(userId);
            assertThat(splits.get(0).getAmount()).isEqualByComparingTo("900");
        }

        @Test
        @DisplayName("equally, someone who is not on the trip - refused")
        void update_equal_outsider() {
            UpdateExpenseRequest request = UpdateExpenseRequest.builder()
                    .splitType(SplitType.EQUAL).splits(List.of(of(UUID.randomUUID()))).build();

            assertThatThrownBy(() -> expenseService.updateExpense(expenseId, request, userId))
                    .isInstanceOf(ValidationException.class);
        }

        @Test
        @DisplayName("by amount, shares without an amount - the new shares, checked against the amount it has")
        void update_custom_newShares() {
            testExpense.setSplitType(SplitType.CUSTOM);

            expenseService.updateExpense(expenseId, UpdateExpenseRequest.builder()
                    .splitType(SplitType.CUSTOM)
                    .splits(List.of(
                            CreateExpenseRequest.SplitRequest.builder().userId(userId).amount(new BigDecimal("700")).build(),
                            CreateExpenseRequest.SplitRequest.builder().userId(otherId).amount(new BigDecimal("300")).build()))
                    .build(), userId);

            verify(expenseSplitRepository).deleteByExpenseId(expenseId);
            assertThat(savedSplits()).extracting(ExpenseSplit::getAmount).satisfiesExactly(
                    first -> assertThat((BigDecimal) first).isEqualByComparingTo("700"),
                    second -> assertThat((BigDecimal) second).isEqualByComparingTo("300"));

            UpdateExpenseRequest short200 = UpdateExpenseRequest.builder()
                    .splits(List.of(CreateExpenseRequest.SplitRequest.builder().userId(userId).amount(new BigDecimal("800")).build()))
                    .build();
            assertThatThrownBy(() -> expenseService.updateExpense(expenseId, short200, userId))
                    .isInstanceOf(ValidationException.class);
        }

        @Test
        @DisplayName("not shared equally, an amount without shares - the shares keep their proportions and add up to the new amount")
        void update_custom_newAmountOnly() {
            testExpense.setSplitType(SplitType.CUSTOM);
            when(expenseSplitRepository.findByExpenseId(expenseId)).thenReturn(List.of(
                    ExpenseSplit.builder().expenseId(expenseId).userId(userId).amount(new BigDecimal("700")).build(),
                    ExpenseSplit.builder().expenseId(expenseId).userId(otherId).amount(new BigDecimal("300")).build()));

            expenseService.updateExpense(expenseId, UpdateExpenseRequest.builder().amount(new BigDecimal("2000")).build(), userId);

            verify(expenseSplitRepository).deleteByExpenseId(expenseId);
            List<ExpenseSplit> splits = savedSplits();
            assertThat(splits).extracting(ExpenseSplit::getUserId).containsExactly(userId, otherId);
            assertThat(splits).extracting(ExpenseSplit::getAmount).satisfiesExactly(
                    first -> assertThat((BigDecimal) first).isEqualByComparingTo("1400"),
                    second -> assertThat((BigDecimal) second).isEqualByComparingTo("600"));
        }

        @Test
        @DisplayName("by amount, neither an amount nor shares - the shares are left alone")
        void update_custom_wordsOnly() {
            testExpense.setSplitType(SplitType.CUSTOM);

            expenseService.updateExpense(expenseId, UpdateExpenseRequest.builder().description("藥妝").build(), userId);

            verify(expenseSplitRepository, never()).deleteByExpenseId(any());
        }

        @Test
        @DisplayName("from equally to by percentage - the type changes and the shares follow the percentages")
        void update_changeOfType() {
            expenseService.updateExpense(expenseId, UpdateExpenseRequest.builder()
                    .splitType(SplitType.PERCENTAGE)
                    .splits(List.of(
                            CreateExpenseRequest.SplitRequest.builder().userId(userId).percentage(new BigDecimal("60")).build(),
                            CreateExpenseRequest.SplitRequest.builder().userId(otherId).percentage(new BigDecimal("40")).build()))
                    .build(), userId);

            assertThat(testExpense.getSplitType()).isEqualTo(SplitType.PERCENTAGE);
            assertThat(savedSplits()).extracting(ExpenseSplit::getAmount).satisfiesExactly(
                    first -> assertThat((BigDecimal) first).isEqualByComparingTo("600"),
                    second -> assertThat((BigDecimal) second).isEqualByComparingTo("400"));
        }
    }

    @Nested
    @DisplayName("deleteExpense")
    class DeleteExpenseTests {

        @Test
        @DisplayName("should delete expense when user is creator")
        void deleteExpense_byCreator_shouldDeleteSuccessfully() {
            // Given
            when(expenseRepository.findById(expenseId)).thenReturn(Optional.of(testExpense));
            when(permissionChecker.canEdit(tripId, userId)).thenReturn(true);

            // When
            expenseService.deleteExpense(expenseId, userId);

            // Then
            verify(expenseSplitRepository).deleteByExpenseId(expenseId);
            verify(expenseRepository).delete(testExpense);
            verify(tripMoneyCaches).evict(tripId);
            Announced.changed(events, tripId, TripArea.EXPENSES);
        }

        @Test
        @DisplayName("should delete expense when user is trip owner")
        void deleteExpense_byTripOwner_shouldDeleteSuccessfully() {
            // Given
            UUID ownerId = UUID.randomUUID();
            UUID creatorId = UUID.randomUUID();
            Expense otherUserExpense = Expense.builder()
                    .id(expenseId)
                    .tripId(tripId)
                    .description("Other's Expense")
                    .amount(new BigDecimal("500"))
                    .paidBy(creatorId)
                    .createdBy(creatorId)
                    .build();

            when(expenseRepository.findById(expenseId)).thenReturn(Optional.of(otherUserExpense));
            when(permissionChecker.canEdit(tripId, ownerId)).thenReturn(true);
            when(permissionChecker.canDelete(tripId, ownerId)).thenReturn(true);

            // When
            expenseService.deleteExpense(expenseId, ownerId);

            // Then
            verify(expenseSplitRepository).deleteByExpenseId(expenseId);
            verify(expenseRepository).delete(otherUserExpense);
            verify(tripMoneyCaches).evict(tripId);
        }

        @Test
        @DisplayName("should throw ForbiddenException when non-creator non-owner tries to delete")
        void deleteExpense_byOtherUser_shouldThrowForbiddenException() {
            // Given
            UUID otherUserId = UUID.randomUUID();
            when(expenseRepository.findById(expenseId)).thenReturn(Optional.of(testExpense));
            when(permissionChecker.canEdit(tripId, otherUserId)).thenReturn(true);
            when(permissionChecker.canDelete(tripId, otherUserId)).thenReturn(false);

            // When & Then
            assertThatThrownBy(() -> expenseService.deleteExpense(expenseId, otherUserId))
                    .isInstanceOf(ForbiddenException.class)
                    .hasMessageContaining("可以刪除");
        }

        @Test
        @DisplayName("should throw ResourceNotFoundException when expense not found")
        void deleteExpense_withNonExistentExpense_shouldThrowResourceNotFoundException() {
            // Given
            when(expenseRepository.findById(expenseId)).thenReturn(Optional.empty());

            // When & Then
            assertThatThrownBy(() -> expenseService.deleteExpense(expenseId, userId))
                    .isInstanceOf(ResourceNotFoundException.class);
        }
    }

    @Nested
    @DisplayName("Edge Cases")
    class EdgeCaseTests {

        @Test
        @DisplayName("should handle null splits gracefully for EQUAL split type")
        void createExpense_withNullSplitsForEqual_shouldSucceed() {
            // Given
            CreateExpenseRequest request = CreateExpenseRequest.builder()
                    .description("Dinner")
                    .amount(new BigDecimal("1000"))
                    .paidBy(userId)
                    .splitType(SplitType.EQUAL)
                    .splits(null)
                    .build();

            TripMember member = TripMember.builder()
                    .tripId(tripId)
                    .userId(userId)
                    .role(Role.OWNER)
                    .build();

            when(permissionChecker.canEdit(tripId, userId)).thenReturn(true);
            when(tripRepository.findById(tripId)).thenReturn(Optional.of(testTrip));
            when(tripMemberRepository.findByTripId(tripId)).thenReturn(Collections.singletonList(member));
            when(userRepository.findById(userId)).thenReturn(Optional.of(testUser));
            when(expenseRepository.save(any(Expense.class))).thenAnswer(invocation -> {
                Expense expense = invocation.getArgument(0);
                expense.setId(expenseId);
                return expense;
            });
            when(expenseSplitRepository.saveAll(any())).thenAnswer(invocation -> invocation.getArgument(0));
            when(expenseSplitRepository.findByExpenseId(expenseId)).thenReturn(Collections.emptyList());
            when(userRepository.findAllById(any())).thenReturn(List.of());

            // When
            ExpenseResponse response = expenseService.createExpense(tripId, request, userId);

            // Then
            assertThat(response).isNotNull();
        }

        @Test
        @DisplayName("should handle zero amount split for CUSTOM type")
        void createExpense_withZeroAmountSplit_shouldSucceed() {
            // Given
            CreateExpenseRequest.SplitRequest split1 = CreateExpenseRequest.SplitRequest.builder()
                    .userId(userId)
                    .amount(new BigDecimal("1000"))
                    .build();
            CreateExpenseRequest.SplitRequest split2 = CreateExpenseRequest.SplitRequest.builder()
                    .userId(testUser2.getId())
                    .amount(BigDecimal.ZERO)
                    .build();

            CreateExpenseRequest request = CreateExpenseRequest.builder()
                    .description("Gift")
                    .amount(new BigDecimal("1000"))
                    .paidBy(userId)
                    .splitType(SplitType.CUSTOM)
                    .splits(Arrays.asList(split1, split2))
                    .build();

            TripMember member1 = TripMember.builder()
                    .tripId(tripId)
                    .userId(userId)
                    .role(Role.OWNER)
                    .build();
            TripMember member2 = TripMember.builder()
                    .tripId(tripId)
                    .userId(testUser2.getId())
                    .role(Role.EDITOR)
                    .build();

            when(permissionChecker.canEdit(tripId, userId)).thenReturn(true);
            when(tripRepository.findById(tripId)).thenReturn(Optional.of(testTrip));
            when(tripMemberRepository.findByTripId(tripId)).thenReturn(Arrays.asList(member1, member2));
            when(userRepository.findById(userId)).thenReturn(Optional.of(testUser));
            when(expenseRepository.save(any(Expense.class))).thenAnswer(invocation -> {
                Expense expense = invocation.getArgument(0);
                expense.setId(expenseId);
                return expense;
            });
            when(expenseSplitRepository.saveAll(any())).thenAnswer(invocation -> invocation.getArgument(0));
            when(expenseSplitRepository.findByExpenseId(expenseId)).thenReturn(Collections.emptyList());
            when(userRepository.findAllById(any())).thenReturn(List.of());

            // When
            ExpenseResponse response = expenseService.createExpense(tripId, request, userId);

            // Then
            assertThat(response).isNotNull();
        }
    }
}
