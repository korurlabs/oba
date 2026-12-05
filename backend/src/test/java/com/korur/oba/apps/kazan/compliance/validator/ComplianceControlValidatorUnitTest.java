package com.korur.oba.apps.kazan.compliance.validator;

// 1. Framework-level
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;

@ExtendWith(MockitoExtension.class)
class ComplianceControlValidatorUnitTest {

    private final UUID organizationId = UUID.randomUUID();
    private final UUID controlId = UUID.randomUUID();

    @Mock
    private ComplianceControlRepository controlRepository;

    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private ComplianceControlValidator validator;

    @Nested
    class EnsureControlExists {

        @Test
        void controlOfTheOrganization_returnsIt() {
            ComplianceControl control = ComplianceControl.builder().name("a").build();
            when(controlRepository.findByIdAndOrganizationId(controlId, organizationId)).thenReturn(Optional.of(control));

            assertThat(validator.ensureControlExists(organizationId, controlId)).isSameAs(control);
        }

        @Test
        void controlOfAnotherOrganization_throwsNotFound() {
            when(controlRepository.findByIdAndOrganizationId(controlId, organizationId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> validator.ensureControlExists(organizationId, controlId))
                    .isInstanceOfSatisfying(NotFoundException.class, exception -> assertThat(exception.getErrorCode())
                            .isEqualTo(ExceptionDomainKazanError.NOT_CONTROL_FOUND.getCode()));
        }
    }

    @Nested
    class EnsureNameIsUnique {

        @Test
        void nameFree_passes() {
            when(controlRepository.existsByOrganizationIdAndName(organizationId, "a")).thenReturn(false);

            assertThatCode(() -> validator.ensureNameIsUnique(organizationId, "a")).doesNotThrowAnyException();
        }

        @Test
        void nameTaken_throwsConflict() {
            when(controlRepository.existsByOrganizationIdAndName(organizationId, "a")).thenReturn(true);

            assertThatThrownBy(() -> validator.ensureNameIsUnique(organizationId, "a"))
                    .isInstanceOfSatisfying(ConflictException.class, exception -> assertThat(exception.getErrorCode())
                            .isEqualTo(ExceptionDomainKazanError.STA_CONTROL_NAME_DUPLICATE.getCode()));
        }

        @Test
        void editKeepingItsOwnName_passes() {
            when(controlRepository.existsByOrganizationIdAndNameAndIdNot(organizationId, "a", controlId)).thenReturn(false);

            assertThatCode(() -> validator.ensureNameIsUnique(organizationId, "a", controlId)).doesNotThrowAnyException();
        }

        @Test
        void editToTheNameOfAnotherControl_throwsConflict() {
            when(controlRepository.existsByOrganizationIdAndNameAndIdNot(organizationId, "a", controlId)).thenReturn(true);

            assertThatThrownBy(() -> validator.ensureNameIsUnique(organizationId, "a", controlId))
                    .isInstanceOf(ConflictException.class);
        }
    }
}
