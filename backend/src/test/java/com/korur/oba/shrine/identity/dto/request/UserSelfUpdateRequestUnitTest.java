package com.korur.oba.shrine.identity.dto.request;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 2. Third-party
import tools.jackson.databind.json.JsonMapper;

class UserSelfUpdateRequestUnitTest {

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @Test
    @DisplayName("A body that still carries the email is read without it, so an older client can save")
    void bodyWithEmail_readsTheOtherFields() {
        // Arrange
        String body = """
                {"email": "person@example.com", "profile": {"firstName": "Jane"}, "userPreferences": {"theme": "dark"}}
                """;

        // Act
        UserSelfUpdateRequest request = jsonMapper.readValue(body, UserSelfUpdateRequest.class);

        // Assert
        assertThat(request.profile().firstName()).isEqualTo("Jane");
        assertThat(request.userPreferences()).containsEntry("theme", "dark");
        assertThat(jsonMapper.writeValueAsString(request)).doesNotContain("email");
    }
}
