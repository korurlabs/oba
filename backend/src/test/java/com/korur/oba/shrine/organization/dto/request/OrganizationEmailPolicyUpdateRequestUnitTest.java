package com.korur.oba.shrine.organization.dto.request;

// 1. Framework-level
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

// 2. Third-party
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;

// 3. Java SDK
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

// 4. Internal
import com.korur.oba.shrine.organization.enums.OrganizationGuestEmailPolicy;

class OrganizationEmailPolicyUpdateRequestUnitTest {

    private static ValidatorFactory validatorFactory;
    private static Validator validator;

    @BeforeAll
    static void setUpValidator() {
        validatorFactory = Validation.buildDefaultValidatorFactory();
        validator = validatorFactory.getValidator();
    }

    @AfterAll
    static void closeValidatorFactory() {
        validatorFactory.close();
    }

    private Set<ConstraintViolation<OrganizationEmailPolicyUpdateRequest>> validate(List<String> domains,
            OrganizationGuestEmailPolicy policy) {
        return validator.validate(new OrganizationEmailPolicyUpdateRequest(domains, policy));
    }

    @Test
    @DisplayName("Lower-case domains and a guest policy are accepted")
    void validate_lowerCaseDomains_returnsNoViolations() {
        // Arrange
        List<String> domains = List.of("korur.com", "fepatex.nl", "a.b.c");

        // Act
        Set<ConstraintViolation<OrganizationEmailPolicyUpdateRequest>> violations =
                validate(domains, OrganizationGuestEmailPolicy.ALLOWED_DOMAINS);

        // Assert
        assertThat(violations).isEmpty();
    }

    @Test
    @DisplayName("An empty list is valid: it lifts the rule")
    void validate_emptyList_returnsNoViolations() {
        // Act
        Set<ConstraintViolation<OrganizationEmailPolicyUpdateRequest>> violations =
                validate(List.of(), OrganizationGuestEmailPolicy.ANY_DOMAIN);

        // Assert
        assertThat(violations).isEmpty();
    }

    @Test
    @DisplayName("A missing list is refused")
    void validate_nullList_returnsViolation() {
        // Act
        Set<ConstraintViolation<OrganizationEmailPolicyUpdateRequest>> violations =
                validate(null, OrganizationGuestEmailPolicy.ANY_DOMAIN);

        // Assert
        assertThat(violations).extracting(v -> v.getPropertyPath().toString()).containsExactly("allowedDomains");
    }

    @Test
    @DisplayName("A missing guest policy is refused")
    void validate_nullGuestPolicy_returnsViolation() {
        // Act
        Set<ConstraintViolation<OrganizationEmailPolicyUpdateRequest>> violations = validate(List.of(), null);

        // Assert
        assertThat(violations).extracting(v -> v.getPropertyPath().toString()).containsExactly("guestPolicy");
    }

    @Test
    @DisplayName("A null element in the list is refused")
    void validate_nullElement_returnsViolation() {
        // Arrange
        List<String> domains = Arrays.asList("korur.com", null);

        // Act
        Set<ConstraintViolation<OrganizationEmailPolicyUpdateRequest>> violations =
                validate(domains, OrganizationGuestEmailPolicy.ALLOWED_DOMAINS);

        // Assert
        assertThat(violations).hasSize(1);
    }

    @Test
    @DisplayName("More than 20 domains are refused")
    void validate_twentyOneDomains_returnsViolation() {
        // Arrange
        List<String> domains = new ArrayList<>();
        for (int index = 0; index < 21; index++) {
            domains.add("d" + index + ".com");
        }

        // Act
        Set<ConstraintViolation<OrganizationEmailPolicyUpdateRequest>> violations =
                validate(domains, OrganizationGuestEmailPolicy.ALLOWED_DOMAINS);

        // Assert
        assertThat(violations).hasSize(1);
        assertThat(violations.iterator().next().getPropertyPath().toString()).isEqualTo("allowedDomains");
    }

    @Test
    @DisplayName("Exactly 20 domains are accepted")
    void validate_twentyDomains_returnsNoViolations() {
        // Arrange
        List<String> domains = new ArrayList<>();
        for (int index = 0; index < 20; index++) {
            domains.add("d" + index + ".com");
        }

        // Act
        Set<ConstraintViolation<OrganizationEmailPolicyUpdateRequest>> violations =
                validate(domains, OrganizationGuestEmailPolicy.ALLOWED_DOMAINS);

        // Assert
        assertThat(violations).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Korur.com", "KORUR.COM", "korur", "-a.com", "a-.com", "x@y.com", "a..com", "a b.com",
            " korur.com", "korur.com ", ""})
    @DisplayName("A domain that is not a lower-case, trimmed domain name is refused, so no normalisation is needed later")
    void validate_malformedDomain_returnsViolation(String domain) {
        // Act
        Set<ConstraintViolation<OrganizationEmailPolicyUpdateRequest>> violations =
                validate(List.of(domain), OrganizationGuestEmailPolicy.ALLOWED_DOMAINS);

        // Assert
        assertThat(violations).hasSize(1);
    }

    @Test
    @DisplayName("A label longer than 63 characters is refused")
    void validate_overlongLabel_returnsViolation() {
        // Arrange
        String domain = "a".repeat(64) + ".com";

        // Act
        Set<ConstraintViolation<OrganizationEmailPolicyUpdateRequest>> violations =
                validate(List.of(domain), OrganizationGuestEmailPolicy.ALLOWED_DOMAINS);

        // Assert
        assertThat(violations).hasSize(1);
    }
}
