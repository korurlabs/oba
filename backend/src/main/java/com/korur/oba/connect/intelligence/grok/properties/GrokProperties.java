package com.korur.oba.connect.intelligence.grok.properties;

/**
 * Properties class for Grok (xAI) API configuration.
 * Maps properties from application.properties with prefix "intelligence.grok".
 */
public class GrokProperties {
    private String apiKey;
    private String baseUrl = "https://api.x.ai/v1";
    private String model = "grok-2";
    private int maxTokens = 2048;

    public String getApiKey() {
        return apiKey;
    }

    public void setApiKey(String apiKey) {
        this.apiKey = apiKey;
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    public String getModel() {
        return model;
    }

    public void setModel(String model) {
        this.model = model;
    }

    public int getMaxTokens() {
        return maxTokens;
    }

    public void setMaxTokens(int maxTokens) {
        this.maxTokens = maxTokens;
    }
}
