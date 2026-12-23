package com.wego.service;

import java.util.function.Consumer;
import com.wego.testsupport.TestPermissions;
import com.wego.exception.ListenerGoneException;
import com.wego.config.ChatProperties;
import com.wego.domain.permission.PermissionChecker;
import com.wego.dto.response.ChatResponse;
import com.wego.entity.Activity;
import com.wego.entity.Place;
import com.wego.entity.Trip;
import com.wego.exception.AssistantUnavailableException;
import com.wego.exception.BusinessException;
import com.wego.exception.ForbiddenException;
import com.wego.exception.RateLimitedException;
import com.wego.exception.ValidationException;
import com.wego.repository.ActivityRepository;
import com.wego.repository.PlaceRepository;
import com.wego.repository.TripRepository;
import com.wego.service.external.GeminiClient;
import com.wego.service.external.GeminiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import com.wego.demo.DemoDataProvider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("ChatService")
class ChatServiceTest {

    @Mock
    private GeminiClient geminiClient;
    @Mock
    private TripRepository tripRepository;
    @Mock
    private ActivityRepository activityRepository;
    @Mock
    private PlaceRepository placeRepository;
    @Mock
    private PermissionChecker permissionChecker;
    @Mock
    private RateLimitService rateLimitService;
    @Mock
    private ChatProperties chatProperties;
    @Mock
    private DemoDataProvider demoDataProvider;

    private ChatService chatService;

    private UUID tripId;
    private UUID userId;
    private Trip trip;

    @BeforeEach
    void setUp() {
        TestPermissions.enforce(permissionChecker);
        // The trip is written down by the real builder, over the mocked repositories
        chatService = new ChatService(geminiClient, tripRepository, permissionChecker, rateLimitService,
                chatProperties, demoDataProvider, new TripContextBuilder(activityRepository, placeRepository));
        tripId = UUID.randomUUID();
        userId = UUID.randomUUID();

        trip = Trip.builder()
                .id(tripId)
                .title("東京五日遊")
                .description("日本旅行")
                .startDate(LocalDate.now().minusDays(2))
                .endDate(LocalDate.now().plusDays(2))
                .ownerId(userId)
                .build();
    }

    @Nested
    @DisplayName("Permission checks")
    class PermissionChecks {

        @Test
        @DisplayName("should throw ForbiddenException when user is not a trip member")
        void shouldThrowWhenNotMember() {
            when(permissionChecker.canView(tripId, userId)).thenReturn(false);

            assertThatThrownBy(() -> chatService.chat(tripId, userId, "test", null, false))
                    .isInstanceOf(ForbiddenException.class);

            verify(geminiClient, never()).chatWithMetadata(anyString(), anyString(), anyBoolean());
        }
    }

    @Nested
    @DisplayName("Rate limiting")
    class RateLimiting {

        @Test
        @DisplayName("should throw RateLimitedException when rate limited")
        void shouldThrowWhenRateLimited() {
            when(permissionChecker.canView(tripId, userId)).thenReturn(true);
            when(chatProperties.getRateLimitPerMinute()).thenReturn(5);
            doThrow(new RateLimitedException()).when(rateLimitService).require("chat:" + userId, 5);

            assertThatThrownBy(() -> chatService.chat(tripId, userId, "test", null, false))
                    .isInstanceOf(RateLimitedException.class)
                    .satisfies(e -> assertThat(((BusinessException) e).getErrorCode()).isEqualTo("RATE_LIMITED"));

            verify(geminiClient, never()).chatWithMetadata(anyString(), anyString(), anyBoolean());
        }
    }

    @Nested
    @DisplayName("Successful chat")
    class SuccessfulChat {

        @BeforeEach
        void setUp() {
            when(permissionChecker.canView(tripId, userId)).thenReturn(true);
            when(chatProperties.getRateLimitPerMinute()).thenReturn(5);
            when(tripRepository.findById(tripId)).thenReturn(Optional.of(trip));
        }

        @Test
        @DisplayName("should return AI reply on successful chat")
        void shouldReturnReply() {
            when(activityRepository.findByTripIdOrderByDayAscSortOrderAsc(tripId))
                    .thenReturn(List.of());
            when(geminiClient.chatWithMetadata(anyString(), anyString(), anyBoolean()))
                    .thenReturn(new GeminiClient.GeminiChatResult("推薦你去鼎泰豐！", List.of()));

            ChatResponse response = chatService.chat(tripId, userId, "推薦餐廳", null, false);

            assertThat(response.getReply()).isEqualTo("推薦你去鼎泰豐！");
        }

        @Test
        @DisplayName("should keep system prompt clean and pass trip context in user message")
        void shouldSeparateSystemPromptAndTripContext() {
            when(activityRepository.findByTripIdOrderByDayAscSortOrderAsc(tripId))
                    .thenReturn(List.of());
            when(geminiClient.chatWithMetadata(anyString(), anyString(), anyBoolean())).thenReturn(new GeminiClient.GeminiChatResult("reply", List.of()));

            chatService.chat(tripId, userId, "test", null, false);

            ArgumentCaptor<String> systemCaptor = ArgumentCaptor.forClass(String.class);
            ArgumentCaptor<String> userCaptor = ArgumentCaptor.forClass(String.class);
            verify(geminiClient).chatWithMetadata(systemCaptor.capture(), userCaptor.capture(), anyBoolean());

            // System prompt should contain instructions but NOT trip-specific data
            String systemPrompt = systemCaptor.getValue();
            assertThat(systemPrompt).contains("旅遊助手");
            assertThat(systemPrompt).contains("範圍限制");
            assertThat(systemPrompt).contains("時空感知");
            assertThat(systemPrompt).doesNotContain("東京五日遊");

            // User message should contain trip context + user question
            String userMessage = userCaptor.getValue();
            assertThat(userMessage).contains("東京五日遊");
            assertThat(userMessage).contains("行程資料");
            assertThat(userMessage).contains("使用者問題：test");
        }

        @Test
        @DisplayName("should include all activities grouped by date in compact format")
        void shouldIncludeAllActivities() {
            UUID placeId1 = UUID.randomUUID();
            UUID placeId2 = UUID.randomUUID();
            Activity activity1 = Activity.builder()
                    .tripId(tripId)
                    .day(3)
                    .startTime(LocalTime.of(9, 0))
                    .durationMinutes(120)
                    .placeId(placeId1)
                    .build();
            Activity activity2 = Activity.builder()
                    .tripId(tripId)
                    .day(5)
                    .startTime(LocalTime.of(14, 0))
                    .durationMinutes(60)
                    .placeId(placeId2)
                    .build();

            Place place1 = Place.builder()
                    .id(placeId1)
                    .name("淺草寺")
                    .address("東京都台東區淺草2-3-1")
                    .latitude(35.7148)
                    .longitude(139.7967)
                    .build();
            Place place2 = Place.builder()
                    .id(placeId2)
                    .name("東京鐵塔")
                    .address("東京都港區芝公園4-2-8")
                    .latitude(35.6586)
                    .longitude(139.7454)
                    .build();

            when(activityRepository.findByTripIdOrderByDayAscSortOrderAsc(tripId))
                    .thenReturn(List.of(activity1, activity2));
            when(placeRepository.findAllById(any()))
                    .thenReturn(List.of(place1, place2));
            when(geminiClient.chatWithMetadata(anyString(), anyString(), anyBoolean())).thenReturn(new GeminiClient.GeminiChatResult("reply", List.of()));

            chatService.chat(tripId, userId, "test", null, false);

            ArgumentCaptor<String> userCaptor = ArgumentCaptor.forClass(String.class);
            verify(geminiClient).chatWithMetadata(anyString(), userCaptor.capture(), anyBoolean());

            String userMessage = userCaptor.getValue();
            // Compact format: time ranges instead of duration
            assertThat(userMessage).contains("淺草寺");
            assertThat(userMessage).contains("09:00-11:00");
            assertThat(userMessage).contains("東京鐵塔");
            assertThat(userMessage).contains("14:00-15:00");
            // geo: coordinates instead of addresses
            assertThat(userMessage).contains("geo:35.7148,139.7967");
            assertThat(userMessage).doesNotContain("東京都台東區淺草2-3-1");
            // Day headers
            assertThat(userMessage).contains("各日行程");
            assertThat(userMessage).contains("【Day");
        }
    }

    @Nested
    @DisplayName("Timezone resolution")
    class TimezoneResolution {

        @Test
        @DisplayName("should resolve valid timezone")
        void shouldResolveValidTimezone() {
            ZoneId zone = chatService.resolveZone("Asia/Tokyo");
            assertThat(zone).isEqualTo(ZoneId.of("Asia/Tokyo"));
        }

        @Test
        @DisplayName("should fallback to system default for invalid timezone")
        void shouldFallbackForInvalidTimezone() {
            ZoneId zone = chatService.resolveZone("Invalid/Zone");
            assertThat(zone).isEqualTo(ZoneId.systemDefault());
        }

        @Test
        @DisplayName("should fallback to system default for null timezone")
        void shouldFallbackForNullTimezone() {
            ZoneId zone = chatService.resolveZone(null);
            assertThat(zone).isEqualTo(ZoneId.systemDefault());
        }
    }

    @Nested
    @DisplayName("User message sanitization")
    class UserMessageSanitization {

        @Test
        @DisplayName("should remove zero-width characters from user message")
        void shouldRemoveZeroWidthChars() {
            String input = "推薦\u200B餐廳\u200D\uFEFF";
            String sanitized = ChatService.sanitizeUserMessage(input);

            assertThat(sanitized).isEqualTo("推薦餐廳");
        }

        @Test
        @DisplayName("should reject message exceeding 2000 bytes")
        void shouldRejectOversizedMessage() {
            String emojiMessage = "\uD83D\uDE00".repeat(501);

            assertThatThrownBy(() -> ChatService.sanitizeUserMessage(emojiMessage))
                    .isInstanceOf(ValidationException.class);
        }

        @Test
        @DisplayName("should allow normal mixed Chinese and emoji message")
        void shouldAllowNormalMessage() {
            String normal = "推薦東京的餐廳 \uD83C\uDF63";
            String sanitized = ChatService.sanitizeUserMessage(normal);

            assertThat(sanitized).contains("推薦東京的餐廳");
            assertThat(sanitized).contains("\uD83C\uDF63");
        }

        @Test
        @DisplayName("should remove control characters except newline")
        void shouldRemoveControlCharsExceptNewline() {
            String input = "第一行\n第二行\u0000\u0007";
            String sanitized = ChatService.sanitizeUserMessage(input);

            assertThat(sanitized).contains("\n");
            assertThat(sanitized).doesNotContain("\u0000");
            assertThat(sanitized).doesNotContain("\u0007");
        }
    }

    @Nested
    @DisplayName("Gemini error handling")
    class GeminiErrorHandling {

        @BeforeEach
        void setUp() {
            when(permissionChecker.canView(tripId, userId)).thenReturn(true);
            when(chatProperties.getRateLimitPerMinute()).thenReturn(5);
            when(tripRepository.findById(tripId)).thenReturn(Optional.of(trip));
            when(activityRepository.findByTripIdOrderByDayAscSortOrderAsc(tripId))
                    .thenReturn(List.of());
        }

        @Test
        @DisplayName("a failing model is an error, not a reply that apologises")
        void geminiFailureIsAnError() {
            when(geminiClient.chatWithMetadata(anyString(), anyString(), anyBoolean()))
                    .thenThrow(GeminiException.apiError("API error"));

            assertThatThrownBy(() -> chatService.chat(tripId, userId, "test", null, false))
                    .isInstanceOf(AssistantUnavailableException.class)
                    .satisfies(e -> assertThat(((AssistantUnavailableException) e).isTimedOut()).isFalse());
        }

        @Test
        @DisplayName("a model that takes too long is told apart from one that fails")
        void geminiTimeoutIsMarked() {
            when(geminiClient.chatWithMetadata(anyString(), anyString(), anyBoolean()))
                    .thenThrow(GeminiException.timeout());

            assertThatThrownBy(() -> chatService.chat(tripId, userId, "test", null, false))
                    .isInstanceOf(AssistantUnavailableException.class)
                    .satisfies(e -> assertThat(((AssistantUnavailableException) e).isTimedOut()).isTrue());
        }

        @Test
        @DisplayName("an open circuit breaker is unavailable too")
        void circuitBreakerIsUnavailable() {
            when(geminiClient.chatWithMetadata(anyString(), anyString(), anyBoolean()))
                    .thenThrow(GeminiException.circuitBreakerOpen());

            assertThatThrownBy(() -> chatService.chat(tripId, userId, "test", null, false))
                    .isInstanceOf(AssistantUnavailableException.class)
                    .hasCauseInstanceOf(GeminiException.class);
        }
    }

    @Nested
    @DisplayName("The sample trip's assistant")
    class DemoChat {

        private static final String KEY = "demo:chat:session-1";

        @Test
        @DisplayName("answers from the sample trip, without search, and keeps the question it used")
        void answersAndKeepsTheQuestion() {
            when(rateLimitService.tryReserve(KEY, 3)).thenReturn(true);
            when(demoDataProvider.getDemoTripContextForChat()).thenReturn("東京五天四夜");
            when(geminiClient.chatWithMetadata(anyString(), anyString(), eq(false)))
                    .thenReturn(new GeminiClient.GeminiChatResult("先去淺草。", List.of()));

            ChatResponse response = chatService.demoChat("第二天怎麼排？", "session-1");

            assertThat(response.getReply()).isEqualTo("先去淺草。");
            assertThat(response.getSources()).isNull();
            ArgumentCaptor<String> payload = ArgumentCaptor.forClass(String.class);
            verify(geminiClient).chatWithMetadata(anyString(), payload.capture(), eq(false));
            assertThat(payload.getValue()).contains("東京五天四夜").contains("第二天怎麼排？");
            verify(rateLimitService, never()).release(anyString());
        }

        @Test
        @DisplayName("refuses once the session's questions are used, without calling the model")
        void refusesWhenUsedUp() {
            when(rateLimitService.tryReserve(KEY, 3)).thenReturn(false);

            assertThatThrownBy(() -> chatService.demoChat("再一題", "session-1"))
                    .isInstanceOf(RateLimitedException.class);

            verify(geminiClient, never()).chatWithMetadata(anyString(), anyString(), anyBoolean());
            verify(rateLimitService, never()).release(anyString());
        }

        @Test
        @DisplayName("a question the model failed to answer is given back")
        void failureGivesTheQuestionBack() {
            when(rateLimitService.tryReserve(KEY, 3)).thenReturn(true);
            when(demoDataProvider.getDemoTripContextForChat()).thenReturn("東京五天四夜");
            when(geminiClient.chatWithMetadata(anyString(), anyString(), eq(false)))
                    .thenThrow(GeminiException.timeout());

            assertThatThrownBy(() -> chatService.demoChat("哈囉", "session-1"))
                    .isInstanceOf(AssistantUnavailableException.class)
                    .satisfies(e -> assertThat(((AssistantUnavailableException) e).isTimedOut()).isTrue());

            verify(rateLimitService).release(KEY);
        }

        @Test
        @DisplayName("a question that was refused for its length is given back")
        void rejectedQuestionIsGivenBack() {
            when(rateLimitService.tryReserve(KEY, 3)).thenReturn(true);

            assertThatThrownBy(() -> chatService.demoChat("長".repeat(5000), "session-1"))
                    .isInstanceOf(ValidationException.class);

            verify(rateLimitService).release(KEY);
            verify(geminiClient, never()).chatWithMetadata(anyString(), anyString(), anyBoolean());
        }
    }

    @Nested
    @DisplayName("A question in two steps (for an answer that is streamed)")
    class PrepareAndAnswer {

        private static final String KEY = "demo:chat:session-1";
        private final PreparedChat tripChat = new PreparedChat("行程資料\n使用者問題：午餐", true, null, "trip");
        private final PreparedChat demoChat = new PreparedChat("行程資料\n使用者問題：午餐", false, KEY, "demo");

        @SuppressWarnings("unchecked")
        private void modelStreams(boolean search, String... pieces) {
            when(geminiClient.streamChat(anyString(), anyString(), eq(search), any(Consumer.class))).thenAnswer(call -> {
                Consumer<String> onText = call.getArgument(3);
                for (String piece : pieces) {
                    onText.accept(piece);
                }
                return new GeminiClient.GeminiChatResult(String.join("", pieces),
                        List.of(new GeminiClient.GeminiChatResult.SearchSource("來源", "https://example.com/")));
            });
        }

        @Test
        @DisplayName("preparing checks membership and the rate limit, and builds what the model gets — without calling it")
        void prepare() {
            when(permissionChecker.canView(tripId, userId)).thenReturn(true);
            when(chatProperties.getRateLimitPerMinute()).thenReturn(5);
            when(tripRepository.findById(tripId)).thenReturn(Optional.of(trip));

            PreparedChat prepared = chatService.prepare(tripId, userId, "午餐吃什麼", "Asia/Tokyo", true);

            assertThat(prepared.payload()).contains("東京五日遊").endsWith("使用者問題：午餐吃什麼");
            assertThat(prepared.searchGrounding()).isTrue();
            assertThat(prepared.reservedKey()).isNull();
            verify(geminiClient, never()).chatWithMetadata(anyString(), anyString(), anyBoolean());
        }

        @Test
        @DisplayName("preparing refuses someone who is not in the trip, and someone who asks too often")
        void prepareRefuses() {
            when(permissionChecker.canView(tripId, userId)).thenReturn(false);
            assertThatThrownBy(() -> chatService.prepare(tripId, userId, "午餐", null, false))
                    .isInstanceOf(ForbiddenException.class);

            when(permissionChecker.canView(tripId, userId)).thenReturn(true);
            when(chatProperties.getRateLimitPerMinute()).thenReturn(5);
            doThrow(new RateLimitedException()).when(rateLimitService).require("chat:" + userId, 5);
            assertThatThrownBy(() -> chatService.prepare(tripId, userId, "午餐", null, false))
                    .isInstanceOf(RateLimitedException.class);
        }

        @Test
        @DisplayName("preparing a demo question reserves one of the session's three")
        void prepareDemo() {
            when(rateLimitService.tryReserve(KEY, 3)).thenReturn(true);
            when(demoDataProvider.getDemoTripContextForChat()).thenReturn("東京五天四夜");

            PreparedChat prepared = chatService.prepareDemo("第二天怎麼排？", "session-1");

            assertThat(prepared.payload()).contains("東京五天四夜").endsWith("使用者問題：第二天怎麼排？");
            assertThat(prepared.searchGrounding()).isFalse();
            assertThat(prepared.reservedKey()).isEqualTo(KEY);
            verify(rateLimitService, never()).release(anyString());
        }

        @Test
        @DisplayName("a streamed answer is handed over piece by piece and returned whole, with its sources")
        void streamed() {
            modelStreams(true, "午餐", "可以去", "一蘭。");
            List<String> pieces = new java.util.ArrayList<>();

            ChatResponse response = chatService.answer(tripChat, pieces::add);

            assertThat(pieces).containsExactly("午餐", "可以去", "一蘭。");
            assertThat(response.getReply()).isEqualTo("午餐可以去一蘭。");
            assertThat(response.getSources()).singleElement()
                    .satisfies(source -> assertThat(source.getUrl()).isEqualTo("https://example.com/"));
            verify(geminiClient, never()).chatWithMetadata(anyString(), anyString(), anyBoolean());
        }

        @Test
        @SuppressWarnings("unchecked")
        @DisplayName("a streamed answer the model does not finish: the assistant is unavailable, and a demo question is given back")
        void streamFails() {
            when(geminiClient.streamChat(anyString(), anyString(), eq(false), any(Consumer.class))).thenAnswer(call -> {
                call.<Consumer<String>>getArgument(3).accept("午餐");
                throw GeminiException.timeout();
            });

            assertThatThrownBy(() -> chatService.answer(demoChat, piece -> { }))
                    .isInstanceOf(AssistantUnavailableException.class)
                    .satisfies(e -> assertThat(((AssistantUnavailableException) e).isTimedOut()).isTrue());

            verify(rateLimitService).release(KEY);
        }

        @Test
        @DisplayName("a visitor who leaves half-way through a demo answer has used the question")
        void leavingHalfWayCounts() {
            modelStreams(false, "午餐", "可以去", "一蘭。");
            List<String> pieces = new java.util.ArrayList<>();

            assertThatThrownBy(() -> chatService.answer(demoChat, piece -> {
                if (!pieces.isEmpty()) {
                    throw new ListenerGoneException();
                }
                pieces.add(piece);
            })).isInstanceOf(ListenerGoneException.class);

            verify(rateLimitService, never()).release(anyString());
        }

        @Test
        @DisplayName("a visitor who is gone before anything arrived gets the question back")
        void leavingBeforeAnythingArrived() {
            modelStreams(false, "午餐", "可以去");

            assertThatThrownBy(() -> chatService.answer(demoChat, piece -> {
                throw new ListenerGoneException();
            })).isInstanceOf(ListenerGoneException.class);

            verify(rateLimitService).release(KEY);
        }

        @Test
        @DisplayName("abandoning gives a demo question back and does nothing for a trip's question")
        void abandon() {
            chatService.abandon(tripChat);
            verify(rateLimitService, never()).release(anyString());

            chatService.abandon(demoChat);
            verify(rateLimitService).release(KEY);
        }
    }
}
