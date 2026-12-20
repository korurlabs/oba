package com.korur.oba.dojo.audit.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.audit.dto.request.AuditLogRequest;
import com.korur.oba.dojo.audit.entity.AuditLog;
import com.korur.oba.dojo.audit.mapper.AuditLogMapper;
import com.korur.oba.dojo.audit.repository.AuditLogRepository;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Pins that an audit row written in the caller's transaction is saved there and demands a transaction,
 * so it commits and rolls back with the change it records.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Writing audit rows")
class AuditServiceImplUnitTest {

    @Mock
    private AuditLogRepository auditLogRepository;

    @Mock
    private AuditLogMapper auditLogMapper;

    @Mock
    private LoggingService loggingService;

    private AuditServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new AuditServiceImpl(auditLogRepository, auditLogMapper, loggingService);
    }

    @Nested
    @DisplayName("logInCurrentTransaction")
    class LogInCurrentTransaction {

        @Test
        @DisplayName("The audit row is saved as the mapper builds it")
        void request_isSaved() {
            // Arrange: a request and the row the mapper builds from it.
            AuditLogRequest request = new AuditLogRequest(UUID.randomUUID(), UUID.randomUUID(), "ACTION", "Entity",
                    UUID.randomUUID(), null, null);
            AuditLog row = new AuditLog();
            when(auditLogMapper.toEntity(request)).thenReturn(row);

            // Act: the row is written.
            service.logInCurrentTransaction(request);

            // Assert: the row was saved.
            verify(auditLogRepository).save(row);
        }

        @Test
        @DisplayName("The write joins the caller's transaction and refuses to run without one")
        void write_demandsTheCallersTransaction() throws Exception {
            // Arrange: the transaction settings of the method.
            Transactional transactional = AuditServiceImpl.class
                    .getMethod("logInCurrentTransaction", AuditLogRequest.class)
                    .getAnnotation(Transactional.class);

            // Act and Assert: the propagation is MANDATORY.
            assertThat(transactional.propagation()).isEqualTo(Propagation.MANDATORY);
        }
    }
}
