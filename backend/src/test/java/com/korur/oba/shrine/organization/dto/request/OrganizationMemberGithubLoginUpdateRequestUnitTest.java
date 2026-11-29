package com.korur.oba.shrine.organization.dto.request;

// 1. Framework-level
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

// 2. Third-party
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;

// 3. Java SDK
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The login format follows GitHub's username rules: letters, digits and single dashes, no dash first or last,
 * at most 39 characters.
 */
class OrganizationMemberGithubLoginUpdateRequestUnitTest {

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

    private Set<String> violatedProperties(String githubLogin) {
        return validator.validate(new OrganizationMemberGithubLoginUpdateRequest(githubLogin)).stream()
                .map(violation -> violation.getPropertyPath().toString())
                .collect(Collectors.toSet());
    }

    @ParameterizedTest
    @ValueSource(strings = {"octocat", "Octo-Cat", "a", "1234", "mona-lisa-octo", "a-b-c-d"})
    void validate_githubUsernames_returnsNoViolations(String githubLogin) {
        assertTrue(violatedProperties(githubLogin).isEmpty());
    }

    @Test
    void validate_nullLogin_returnsNoViolations() {
        assertTrue(violatedProperties(null).isEmpty());
    }

    @Test
    void validate_thirtyNineCharacters_returnsNoViolations() {
        assertTrue(violatedProperties("a".repeat(39)).isEmpty());
    }

    @Test
    void validate_thirtyNineCharactersWithDashes_returnsNoViolations() {
        assertTrue(violatedProperties("a-".repeat(19) + "a").isEmpty());
    }

    @Test
    void validate_fortyCharacters_returnsLoginViolation() {
        assertEquals(Set.of("githubLogin"), violatedProperties("a".repeat(40)));
    }

    @ParameterizedTest
    @ValueSource(ints = {10_000, 100_000})
    void validate_manyThousandCharacters_returnsLoginViolation(int length) {
        assertEquals(Set.of("githubLogin"), violatedProperties("a".repeat(length)));
        assertEquals(Set.of("githubLogin"), violatedProperties("a-".repeat(length / 2) + "a"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"-octocat", "octocat-", "-", "octo--cat", "mona-_acme"})
    void validate_dashFirstLastOrDoubled_returnsLoginViolation(String githubLogin) {
        assertEquals(Set.of("githubLogin"), violatedProperties(githubLogin));
    }

    @ParameterizedTest
    @ValueSource(strings = {"octo_acme", "acme_admin", "mona-lisa_acme", "_acme", "octocat_", "octo__acme"})
    void validate_underscore_returnsLoginViolation(String githubLogin) {
        assertEquals(Set.of("githubLogin"), violatedProperties(githubLogin));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "octo cat", "octo.cat", "octo@cat", "<script>", "octocat\n", "çat"})
    void validate_otherCharactersOrEmpty_returnsLoginViolation(String githubLogin) {
        assertEquals(Set.of("githubLogin"), violatedProperties(githubLogin));
    }
}
