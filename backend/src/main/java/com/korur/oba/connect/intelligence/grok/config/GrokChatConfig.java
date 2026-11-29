package com.korur.oba.connect.intelligence.grok.config;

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
import com.korur.oba.connect.intelligence.grok.properties.GrokProperties;

/**
 * Creates a named ChatClient for Grok (xAI) using its OpenAI-compatible API.
 *
 * The base URL is the OpenAI-compatible root of xAI; the OpenAI client appends the chat
 * completions path to it. A request may take up to two minutes before it times out.
 */
@Configuration
@RequiredArgsConstructor
public class GrokChatConfig {

    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(120);

    @Bean("grokChatClient")
    @ConditionalOnProperty(prefix = "intelligence.grok", name = "api-key")
    public ChatClient grokChatClient(GrokProperties properties) {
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
