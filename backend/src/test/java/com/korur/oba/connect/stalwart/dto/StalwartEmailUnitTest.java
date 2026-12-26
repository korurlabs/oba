package com.korur.oba.connect.stalwart.dto;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

// 2. Third-party
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
@DisplayName("A mail as the mail server describes it")
class StalwartEmailUnitTest {

    private static StalwartEmail read(String mail) {
        return JsonMapper.builder().build().readValue(mail, StalwartEmail.class);
    }

    @Nested
    @DisplayName("Whether it has a mark")
    class HasKeyword {

        @ParameterizedTest(name = "{0}: {1}")
        @CsvSource({"$seen,true", "$flagged,false"})
        @DisplayName("Only the marks it has are set")
        void keyword_isFoundByName(String keyword, boolean isSet) {
            // Act and Assert: a mail that was read.
            assertThat(read("{\"id\":\"m1\",\"keywords\":{\"$seen\":true}}").hasKeyword(keyword)).isEqualTo(isSet);
        }

        @Test
        @DisplayName("One whose marks are not known has none")
        void unknownKeywords_areNotSet() {
            // Act and Assert: the server was not asked for them.
            assertThat(read("{\"id\":\"m1\"}").hasKeyword("$seen")).isFalse();
        }
    }
}
