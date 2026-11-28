package com.wego.service;

import com.wego.dto.response.ChatResponse;
import com.wego.exception.AssistantUnavailableException;
import com.wego.exception.ListenerGoneException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.task.TaskRejectedException;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * @contract
 *   - tests: ChatStreamService — what reaches the sink, and what happens when the pool is full
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ChatStreamService")
class ChatStreamServiceTest {

    private static final PreparedChat CHAT = new PreparedChat("context and question", false, null, "trip");
    private static final PreparedChat DEMO_CHAT = new PreparedChat("context and question", false, "demo:chat:s1", "demo");

    @Mock
    private ChatService chatService;

    /** Records what a stream delivered. */
    private static final class Recorder implements ChatStreamSink {
        final List<String> events = new ArrayList<>();
        boolean gone;

        @Override
        public void text(String delta) {
            if (gone) {
                throw new ListenerGoneException();
            }
            events.add("text:" + delta);
        }

        @Override
        public void done(ChatResponse answer) {
            if (gone) {
                throw new ListenerGoneException();
            }
            events.add("done:" + answer.getReply());
        }

        @Override
        public void failed(boolean timedOut) {
            if (gone) {
                throw new ListenerGoneException();
            }
            events.add("failed:" + timedOut);
        }
    }

    /** Runs the task where it is submitted, so a test sees the whole stream when start returns. */
    private ChatStreamService onThisThread() {
        return new ChatStreamService(chatService, Runnable::run);
    }

    @SuppressWarnings("unchecked")
    private void modelAnswers(PreparedChat chat, String... pieces) {
        when(chatService.answer(eq(chat), any(Consumer.class))).thenAnswer(call -> {
            Consumer<String> onText = call.getArgument(1);
            StringBuilder whole = new StringBuilder();
            for (String piece : pieces) {
                onText.accept(piece);
                whole.append(piece);
            }
            return ChatResponse.builder().reply(whole.toString()).build();
        });
    }

    @Nested
    @DisplayName("an answer")
    class Answer {

        @Test
        @DisplayName("reaches the sink piece by piece, then whole")
        void piecesThenDone() {
            modelAnswers(CHAT, "午餐", "可以去", "一蘭。");
            Recorder sink = new Recorder();

            onThisThread().start(CHAT, false, sink);

            assertThat(sink.events).containsExactly("text:午餐", "text:可以去", "text:一蘭。", "done:午餐可以去一蘭。");
        }

        @Test
        @SuppressWarnings("unchecked")
        @DisplayName("that the model does not finish ends with failed, and says whether it was a timeout")
        void modelFails() {
            when(chatService.answer(eq(CHAT), any(Consumer.class))).thenAnswer(call -> {
                call.<Consumer<String>>getArgument(1).accept("午餐");
                throw new AssistantUnavailableException(true, new RuntimeException("read timed out"));
            });
            Recorder sink = new Recorder();

            onThisThread().start(CHAT, false, sink);

            assertThat(sink.events).containsExactly("text:午餐", "failed:true");
        }

        @Test
        @SuppressWarnings("unchecked")
        @DisplayName("that runs into an unexpected error ends with failed, not with an exception on the pool's thread")
        void unexpectedError() {
            when(chatService.answer(eq(CHAT), any(Consumer.class))).thenThrow(new IllegalStateException("bug"));
            Recorder sink = new Recorder();

            onThisThread().start(CHAT, false, sink);

            assertThat(sink.events).containsExactly("failed:false");
        }

        @Test
        @SuppressWarnings("unchecked")
        @DisplayName("whose listener went away ends quietly: nothing more is sent")
        void listenerGone() {
            when(chatService.answer(eq(CHAT), any(Consumer.class))).thenThrow(new ListenerGoneException());
            Recorder sink = new Recorder();

            onThisThread().start(CHAT, false, sink);

            assertThat(sink.events).isEmpty();
        }

        @Test
        @SuppressWarnings("unchecked")
        @DisplayName("that fails after its listener went away does not throw either")
        void failsAfterListenerGone() {
            when(chatService.answer(eq(CHAT), any(Consumer.class)))
                    .thenThrow(new AssistantUnavailableException(false, new RuntimeException("down")));
            Recorder sink = new Recorder();
            sink.gone = true;

            onThisThread().start(CHAT, false, sink);

            assertThat(sink.events).isEmpty();
        }
    }

    @Nested
    @DisplayName("when the pool is full")
    class Full {

        private final Executor full = task -> {
            throw new TaskRejectedException("full");
        };

        @Test
        @DisplayName("the question is refused at once, as when the assistant is down")
        void refused() {
            ChatStreamService streams = new ChatStreamService(chatService, full);
            Recorder sink = new Recorder();

            assertThatThrownBy(() -> streams.start(CHAT, false, sink))
                    .isInstanceOf(AssistantUnavailableException.class)
                    .satisfies(e -> assertThat(((AssistantUnavailableException) e).isTimedOut()).isFalse());
            assertThat(sink.events).isEmpty();
        }

        @Test
        @DisplayName("a reserved demo question is given back")
        void givesBack() {
            ChatStreamService streams = new ChatStreamService(chatService, full);

            assertThatThrownBy(() -> streams.start(DEMO_CHAT, true, new Recorder()))
                    .isInstanceOf(AssistantUnavailableException.class);

            verify(chatService).abandon(DEMO_CHAT);
        }

        @Test
        @DisplayName("and a refused demo stream does not use up one of the demo's places")
        void placeIsFreed() {
            ChatStreamService streams = new ChatStreamService(chatService, full);
            for (int i = 0; i < ChatStreamService.DEMO_STREAMS + 2; i++) {
                assertThatThrownBy(() -> streams.start(DEMO_CHAT, true, new Recorder()))
                        .isInstanceOf(AssistantUnavailableException.class);
            }

            // The pool has room again: the demo is answered
            List<Runnable> queued = new ArrayList<>();
            ChatStreamService roomy = new ChatStreamService(chatService, queued::add);
            roomy.start(DEMO_CHAT, true, new Recorder());
            assertThat(queued).hasSize(1);
        }
    }

    @Nested
    @DisplayName("the sample trip")
    class Demo {

        @Test
        @DisplayName("gets only a part of the pool: one stream more is refused, a member's is not")
        void demoHasItsOwnLimit() {
            List<Runnable> running = new ArrayList<>();
            ChatStreamService streams = new ChatStreamService(chatService, running::add);

            for (int i = 0; i < ChatStreamService.DEMO_STREAMS; i++) {
                streams.start(DEMO_CHAT, true, new Recorder());
            }
            assertThatThrownBy(() -> streams.start(DEMO_CHAT, true, new Recorder()))
                    .isInstanceOf(AssistantUnavailableException.class);
            verify(chatService).abandon(DEMO_CHAT);

            streams.start(CHAT, false, new Recorder());
            assertThat(running).hasSize(ChatStreamService.DEMO_STREAMS + 1);
            verify(chatService, never()).abandon(CHAT);
        }

        @Test
        @DisplayName("gets its place back when a stream ends, however it ends")
        void placeComesBack() {
            List<Runnable> running = new ArrayList<>();
            ChatStreamService streams = new ChatStreamService(chatService, running::add);
            doThrow(new IllegalStateException("bug")).when(chatService).answer(eq(DEMO_CHAT), any());

            for (int i = 0; i < ChatStreamService.DEMO_STREAMS; i++) {
                streams.start(DEMO_CHAT, true, new Recorder());
            }
            running.forEach(Runnable::run);

            // All three ended (badly): three more can start
            for (int i = 0; i < ChatStreamService.DEMO_STREAMS; i++) {
                streams.start(DEMO_CHAT, true, new Recorder());
            }
            assertThat(running).hasSize(ChatStreamService.DEMO_STREAMS * 2);
        }
    }
}
