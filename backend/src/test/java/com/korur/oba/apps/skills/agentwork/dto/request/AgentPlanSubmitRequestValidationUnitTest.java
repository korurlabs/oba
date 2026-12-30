package com.korur.oba.apps.skills.agentwork.dto.request;

// 1. Framework-level
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 2. Third-party
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.constant.AgentRunConstant;

/**
 * The bean validation of a plan's file scope, which the API answers as 422 GEN_VAL_001. The scope is
 * required, but an empty list passes here: whether the ticket is a drill, the only case an empty scope
 * is allowed, is known only to the service.
 */
class AgentPlanSubmitRequestValidationUnitTest {

    private static final String REPOSITORY = "korurlabs/sandbox";
    private static final String CONTENT = "1. Restore the backup.";

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    private Set<String> invalidFields(AgentPlanSubmitRequest request) {
        Set<String> fields = new HashSet<>();
        for (ConstraintViolation<AgentPlanSubmitRequest> violation : validator.validate(request)) {
            fields.add(violation.getPropertyPath().toString());
        }
        return fields;
    }

    /**
     * An empty file scope passes bean validation, so a drill's plan reaches the service.
     */
    @Test
    void emptyFileScope_isValid() {
        assertThat(invalidFields(new AgentPlanSubmitRequest(REPOSITORY, CONTENT, List.of()))).isEmpty();
    }

    /**
     * A request without a file scope is refused on the fileScope field, with the required message.
     */
    @Test
    void missingFileScope_isInvalid() {
        Set<ConstraintViolation<AgentPlanSubmitRequest>> violations =
                validator.validate(new AgentPlanSubmitRequest(REPOSITORY, CONTENT, null));

        assertThat(violations).hasSize(1);
        ConstraintViolation<AgentPlanSubmitRequest> violation = violations.iterator().next();
        assertThat(violation.getPropertyPath().toString()).isEqualTo("fileScope");
        assertThat(violation.getMessage()).isEqualTo(AgentRunConstant.FILE_SCOPE_REQUIRED_MESSAGE);
    }

    /**
     * A file scope of more than 200 entries is still refused.
     */
    @Test
    void fileScopeOverTheEntryLimit_isInvalid() {
        List<String> paths = new ArrayList<>();
        for (int index = 0; index <= AgentRunConstant.MAX_FILE_SCOPE_ENTRIES; index++) {
            paths.add("docs/file-" + index + ".md");
        }

        assertThat(invalidFields(new AgentPlanSubmitRequest(REPOSITORY, CONTENT, paths)))
                .containsExactly("fileScope");
    }

    /**
     * A blank entry is still refused, so an empty scope is sent as an empty list, never as a list of blanks.
     */
    @Test
    void blankEntry_isInvalid() {
        assertThat(invalidFields(new AgentPlanSubmitRequest(REPOSITORY, CONTENT, List.of(" "))))
                .containsExactly("fileScope[0].<list element>");
    }
}
