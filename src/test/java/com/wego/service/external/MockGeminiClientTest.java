package com.wego.service.external;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import com.wego.exception.ListenerGoneException;
import java.util.List;
import java.util.ArrayList;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("MockGeminiClient")
class MockGeminiClientTest {

    private MockGeminiClient client;

    @BeforeEach
    void setUp() {
        client = new MockGeminiClient();
    }

    @Test
    @DisplayName("should return non-empty travel recommendation")
    void shouldReturnTravelRecommendation() {
        String reply = client.chat("system prompt", "推薦餐廳");

        assertThat(reply).isNotBlank();
        assertThat(reply).contains("推薦");
    }

    @Test
    @DisplayName("should return response with travel-related content")
    void shouldReturnTravelContent() {
        String reply = client.chat("system", "任何問題");

        assertThat(reply).contains("餐廳");
    }

    @Test
    @DisplayName("a streamed answer arrives in several pieces that add up to the whole reply")
    void streamedAnswerArrivesInPieces() {
        MockGeminiClient withoutPause = new MockGeminiClient(0);
        List<String> pieces = new ArrayList<>();

        GeminiClient.GeminiChatResult result = withoutPause.streamChat("system", "推薦餐廳", false, pieces::add);

        assertThat(pieces).hasSizeGreaterThan(2);
        assertThat(String.join("", pieces)).isEqualTo(result.reply());
        assertThat(result.reply()).isEqualTo(withoutPause.chat("system", "推薦餐廳"));
    }

    @Test
    @DisplayName("a listener that stops listening gets nothing more")
    void stopsWhenTheListenerStops() {
        MockGeminiClient withoutPause = new MockGeminiClient(0);
        List<String> pieces = new ArrayList<>();

        assertThatThrownBy(() -> withoutPause.streamChat("system", "推薦餐廳", false, piece -> {
            pieces.add(piece);
            throw new ListenerGoneException();
        })).isInstanceOf(ListenerGoneException.class);

        assertThat(pieces).hasSize(1);
    }
}
