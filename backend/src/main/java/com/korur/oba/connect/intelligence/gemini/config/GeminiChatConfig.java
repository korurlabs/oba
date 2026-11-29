package com.korur.oba.connect.intelligence.gemini.config;

// 1. Framework-level
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Duration;

// 4. Internal
import com.korur.oba.connect.intelligence.gemini.properties.GeminiProperties;

/**
 * Creates a named ChatClient for Google Gemini using its OpenAI-compatible API.
 *
 * The base URL is the OpenAI-compatible root of Gemini; the OpenAI client appends the
 * chat completions path to it. Gemini answers long prompts slowly, so a request may take
 * up to two minutes before it times out.
 */
@Configuration
@RequiredArgsConstructor
public class GeminiChatConfig {

    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(120);

    @Bean("geminiChatClient")
    @ConditionalOnProperty(prefix = "intelligence.gemini", name = "api-key")
    public ChatClient geminiChatClient(GeminiProperties properties) {
        OpenAiChatOptions options = OpenAiChatOptions.builder()
                .baseUrl(properties.getBaseUrl())
                .apiKey(properties.getApiKey())
                .model(properties.getModel())
                .maxTokens(properties.getMaxTokens())
                .timeout(REQUEST_TIMEOUT)
                .build();

        OpenAiChatModel chatModel = OpenAiChatModel.builder()
                .options(options)
                .build();

        return ChatClient.create(chatModel);
    }
}
