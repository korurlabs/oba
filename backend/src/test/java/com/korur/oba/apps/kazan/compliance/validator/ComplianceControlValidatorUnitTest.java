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
import static org.mockito.Mockito.verifyNoInteractions;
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

    /**
     * Purpose:
     * Pins {@link ComplianceControlValidator#ensureVersion}: the stored version passes, any
     * other one is refused with KAZ_STA_031 and the stored version in the error values.
     *
     * Bigger picture:
     * Every client write of a control names the version it read, so two admins cannot
     * overwrite each other unseen; the client shows the stored version to reload.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Nested
    class EnsureVersion {

        /**
         * Purpose:
         * Checks that the stored version passes and nothing is logged.
         *
         * Bigger picture:
         * A client that read the control as it is now may write it.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void storedVersion_passes() {
            ComplianceControl control = ComplianceControl.builder().id(controlId).version(3L).build();

            assertThatCode(() -> validator.ensureVersion(organizationId, control, 3L)).doesNotThrowAnyException();
            verifyNoInteractions(loggingService);
        }

        /**
         * Purpose:
         * Checks that an older version is refused with KAZ_STA_031, the control ID and the stored version.
         *
         * Bigger picture:
         * Someone saved the control after the client read it, so the client must reload first.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void olderVersion_throwsConflictWithTheStoredVersion() {
            ComplianceControl control = ComplianceControl.builder().id(controlId).version(3L).build();

            assertThatThrownBy(() -> validator.ensureVersion(organizationId, control, 2L))
                    .isInstanceOfSatisfying(ConflictException.class, exception -> {
                        assertThat(exception.getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.STA_COMPLIANCE_CONTROL_VERSION_OUTDATED.getCode());
                        assertThat(exception.getErrorValues())
                                .containsEntry("version", 3L)
                                .containsEntry("controlId", controlId.toString());
                    });
        }

        /**
         * Purpose:
         * Checks that a version newer than the stored one is refused too.
         *
         * Bigger picture:
         * No client can have read a version that was never stored, so it is not trusted either.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void newerVersion_throwsConflict() {
            ComplianceControl control = ComplianceControl.builder().id(controlId).version(3L).build();

            assertThatThrownBy(() -> validator.ensureVersion(organizationId, control, 4L))
                    .isInstanceOf(ConflictException.class);
        }
    }
}
