package com.korur.oba.connect.stalwart.util;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

// 4. Internal
import com.korur.oba.connect.stalwart.constant.StalwartConstant;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Which limit a refusal names.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-26
 * @updated 2026-12-26
 */
class StalwartLimitUtilUnitTest {

    @Nested
    @DisplayName("The limit of requests at the same time")
    class IsLimitReached {

        @ParameterizedTest(name = "{0}")
        @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
                {"type":"urn:ietf:params:jmap:error:limit","limit":"maxConcurrentRequests"} | true
                {"limit" : "maxConcurrentRequests", "type" : "urn:ietf:params:jmap:error:limit"} | true
                {"type":"urn:ietf:params:jmap:error:limit","limit":"maxSizeRequest"} | false
                {"type":"urn:ietf:params:jmap:error:limit"} | false
                {"type":"urn:ietf:params:jmap:error:notRequest","limit":"maxConcurrentRequests"} | false
                <html>Bad request</html> | false
                `` | false
                """)
        @DisplayName("Only a refusal that names it counts")
        void refusal_namesItsLimit(String answer, boolean isReached) {
            // Act and Assert: anything else is no reason to send the request again.
            assertThat(StalwartLimitUtil.isLimitReached(answer, StalwartConstant.LIMIT_REQUESTS))
                    .isEqualTo(isReached);
        }
    }
}
