package com.korur.oba.apps.kalkan.page.dto.request;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 2. Third-party
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;

// 3. Java SDK
import java.util.Set;

// 4. Internal
import com.korur.oba.apps.kalkan.page.enums.KalkanLocale;

/**
 * The title limit of a page.
 */
class KalkanPageTranslationRequestUnitTest {

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    @Test
    @DisplayName("A title of 50 characters is accepted")
    void titleOfFiftyCharacters_isValid() {
        // Arrange
        KalkanPageTranslationRequest request =
                new KalkanPageTranslationRequest(KalkanLocale.TR, "ş".repeat(50), "");

        // Act
        Set<ConstraintViolation<KalkanPageTranslationRequest>> violations = validator.validate(request);

        // Assert
        assertThat(violations).isEmpty();
    }

    @Test
    @DisplayName("A title over 50 characters is refused with a message that names the limit")
    void titleOverFiftyCharacters_isRefusedWithTheLimit() {
        // Arrange
        KalkanPageTranslationRequest request =
                new KalkanPageTranslationRequest(KalkanLocale.TR, "ş".repeat(51), "");

        // Act
        Set<ConstraintViolation<KalkanPageTranslationRequest>> violations = validator.validate(request);

        // Assert
        assertThat(violations).extracting(ConstraintViolation::getMessage)
                .containsExactly("Title must be at most 50 characters");
    }
}
