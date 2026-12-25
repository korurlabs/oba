package com.korur.oba.shrine.identity.controller.integration;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

// 4. Internal
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.support.ObaIntegrationTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The email address of a person comes from the sign-in only, so a PUT /users/me that carries one saves the
 * rest of the body and leaves the address as it is.
 */
class UserMeEmailIT extends ObaIntegrationTest {

    @Test
    @DisplayName("An email in the body is ignored while the rest of the profile is saved")
    void updateMe_emailInBody_keepsTheEmailAndSavesTheProfile() throws Exception {
        // Arrange
        User user = createUser();
        String storedEmail = user.getEmail();

        // Act & Assert
        mockMvc.perform(MockMvcRequestBuilders.put("/users/me").with(jwtOf(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"other@example.com\",\"profile\":{\"firstName\":\"Jane\"}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.email").value(storedEmail))
                .andExpect(jsonPath("$.data.profile.firstName").value("Jane"));

        assertEquals(storedEmail, jdbcTemplate.queryForObject("SELECT email FROM shrine.users WHERE id = ?",
                String.class, user.getId()));
    }
}
