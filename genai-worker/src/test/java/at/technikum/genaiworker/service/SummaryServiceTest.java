package at.technikum.genaiworker.service;

import at.technikum.genaiworker.config.GenAiProperties;
import at.technikum.genaiworker.genai.GeminiClient;
import at.technikum.genaiworker.genai.GenAiRequestException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SummaryServiceTest {

    @Mock
    private GeminiClient gemini;

    private SummaryService service;

    @BeforeEach
    void setUp() {
        service = new SummaryService(gemini, new GenAiProperties(null, null, null, null, null, 10));
    }

    @Test
    void summarizesText() {
        when(gemini.generate(anyString(), eq("Hello"))).thenReturn("A greeting.");

        assertThat(service.summarize(1L, "  Hello \n")).isEqualTo("A greeting.");
    }

    @Test
    void shortensLongText() {
        when(gemini.generate(anyString(), eq("0123456789"))).thenReturn("Digits.");

        assertThat(service.summarize(1L, "0123456789ABC")).isEqualTo("Digits.");
    }

    @Test
    void rejectsEmptyTextWithoutCallingGemini() {
        assertThatThrownBy(() -> service.summarize(1L, " \f\n")).isInstanceOf(GenAiRequestException.class);
        verifyNoInteractions(gemini);
    }
}
