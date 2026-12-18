package com.korur.oba.apps.otak.outreach.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.otak.exception.ExceptionDomainOtakError;
import com.korur.oba.apps.otak.outreach.dto.response.OutreachTestSendResponse;
import com.korur.oba.apps.otak.outreach.entity.Outreach;
import com.korur.oba.apps.otak.outreach.entity.OutreachTestSend;
import com.korur.oba.apps.otak.outreach.enums.OutreachStatus;
import com.korur.oba.apps.otak.outreach.enums.OutreachType;
import com.korur.oba.apps.otak.outreach.mapper.OutreachTestSendMapper;
import com.korur.oba.apps.otak.outreach.repository.OutreachRepository;
import com.korur.oba.apps.otak.outreach.repository.OutreachTestSendRepository;
import com.korur.oba.apps.otak.outreach.validator.OutreachValidator;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;

@ExtendWith(MockitoExtension.class)
class OutreachTestSendQueryServiceImplUnitTest {

    private final UUID organizationId = UUID.randomUUID();
    private final UUID outreachId = UUID.randomUUID();

    @Mock
    private OutreachRepository outreachRepository;

    @Mock
    private OutreachTestSendRepository outreachTestSendRepository;

    private OutreachTestSendQueryServiceImpl service;

    @BeforeEach
    void setUp() {
        // The real validator and mapper run over the mocked repositories, so the tenant check is the real one.
        LoggingService loggingService = new LoggingService();
        service = new OutreachTestSendQueryServiceImpl(outreachTestSendRepository,
                new OutreachTestSendMapper(loggingService), new OutreachValidator(outreachRepository, null, null, null, loggingService),
                loggingService);
    }

    private void outreachStored() {
        Outreach outreach = Outreach.builder().id(outreachId).title("Title").type(OutreachType.MAIL)
                .status(OutreachStatus.DRAFT).organizationId(organizationId).build();
        when(outreachRepository.findByIdAndOrganizationId(outreachId, organizationId))
                .thenReturn(Optional.of(outreach));
    }

    private OutreachTestSend testSend(String subject, Instant sentAt) {
        OutreachTestSend testSend = OutreachTestSend.builder().outreachId(outreachId).sentTo("merthan@korur.example")
                .sentAt(sentAt).subject(subject).body("Body").attachmentNames(List.of()).build();
        testSend.setId(UUID.randomUUID());
        return testSend;
    }

    @Nested
    @DisplayName("Listing the test sends of an outreach")
    class ListTestSends {

        @Test
        @DisplayName("The test sends of an outreach of the organization come back newest first")
        void outreachOfTheOrganization_returnsItsTestSendsInStoredOrder() {
            // Arrange
            outreachStored();
            OutreachTestSend newest = testSend("Versie 2", Instant.parse("2026-12-19T10:15:00Z"));
            OutreachTestSend oldest = testSend("Versie 1", Instant.parse("2026-12-18T09:00:00Z"));
            when(outreachTestSendRepository.findNewestFirst(outreachId)).thenReturn(List.of(newest, oldest));

            // Act
            List<OutreachTestSendResponse> responses = service.list(organizationId, outreachId);

            // Assert
            assertThat(responses).hasSize(2);
            assertThat(responses.get(0).id()).isEqualTo(newest.getId());
            assertThat(responses.get(1).id()).isEqualTo(oldest.getId());
        }

        @Test
        @DisplayName("An outreach without tests answers an empty list")
        void outreachWithoutTests_returnsAnEmptyList() {
            // Arrange
            outreachStored();
            when(outreachTestSendRepository.findNewestFirst(outreachId)).thenReturn(List.of());

            // Act
            List<OutreachTestSendResponse> responses = service.list(organizationId, outreachId);

            // Assert
            assertThat(responses).isEmpty();
        }

        @Test
        @DisplayName("An outreach the organization does not have answers not found and no test send is read")
        void unknownOrForeignOutreach_throwsNotFoundBeforeReadingTestSends() {
            // Arrange
            when(outreachRepository.findByIdAndOrganizationId(outreachId, organizationId))
                    .thenReturn(Optional.empty());

            // Act and Assert
            assertThatThrownBy(() -> service.list(organizationId, outreachId))
                    .isInstanceOfSatisfying(NotFoundException.class, exception ->
                            assertThat(exception.getErrorCode())
                                    .isEqualTo(ExceptionDomainOtakError.NOT_OUTREACH_FOUND.getCode()));
            verifyNoInteractions(outreachTestSendRepository);
        }
    }
}
