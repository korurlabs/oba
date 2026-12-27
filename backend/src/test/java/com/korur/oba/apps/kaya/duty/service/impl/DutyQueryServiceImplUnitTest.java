package com.korur.oba.apps.kaya.duty.service.impl;

// 1. Framework-level

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.core.exception.enums.ExceptionDomainKayaError;
import com.korur.oba.apps.kaya.duty.dto.response.DutyDetailResponse;
import com.korur.oba.apps.kaya.duty.entity.Duty;
import com.korur.oba.apps.kaya.duty.mapper.DutyMapper;
import com.korur.oba.apps.kaya.duty.validator.DutyValidator;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Proves that a duty is shown only after the check that the organization has it.
 *
 * Bigger picture:
 * The check itself and the shape of the answer have their own tests; this one covers how the service joins them.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-27
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Reading duties")
class DutyQueryServiceImplUnitTest {

    private final UUID organizationId = UUID.randomUUID();
    private final UUID dutyId = UUID.randomUUID();

    @Mock
    private DutyValidator dutyValidator;

    @Mock
    private DutyMapper dutyMapper;

    // Takes the start and end logs, which the tests do not check.
    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private DutyQueryServiceImpl dutyQueryService;

    @Nested
    @DisplayName("Reading one duty of the organization")
    class GetDuty {

        @Test
        @DisplayName("A duty of the organization is shown as the mapper describes it")
        void dutyOfTheOrganization_isShown() {
            // Arrange: the organization has the duty.
            Duty duty = Duty.builder().id(dutyId).organizationId(organizationId).build();
            DutyDetailResponse describedDuty = DutyDetailResponse.builder().id(dutyId).build();
            when(dutyValidator.ensureDutyExists(organizationId, dutyId)).thenReturn(duty);
            when(dutyMapper.toDetailResponse(duty)).thenReturn(describedDuty);

            // Act: the duty is read.
            DutyDetailResponse dutyDetail = dutyQueryService.getDuty(organizationId, dutyId);

            // Assert: the reader gets that description.
            assertThat(dutyDetail).isSameAs(describedDuty);
        }

        @Test
        @DisplayName("A refused duty is never shown, and no name is looked up for it")
        void refusedDuty_isNeverMapped() {
            // Arrange: the organization does not have the duty.
            NotFoundException refusal = new NotFoundException(ExceptionDomainKayaError.NOT_DUTY_FOUND);
            when(dutyValidator.ensureDutyExists(organizationId, dutyId)).thenThrow(refusal);

            // Act and Assert: the refusal reaches the reader unchanged.
            assertThatThrownBy(() -> dutyQueryService.getDuty(organizationId, dutyId)).isSameAs(refusal);
            // Nothing was mapped, so no name was read either.
            verifyNoInteractions(dutyMapper);
        }
    }
}
