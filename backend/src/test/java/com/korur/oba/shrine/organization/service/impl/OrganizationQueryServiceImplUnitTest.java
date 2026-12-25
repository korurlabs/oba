package com.korur.oba.shrine.organization.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.Mockito.verify;

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.organization.mapper.OrganizationMapper;
import com.korur.oba.shrine.organization.repository.OrganizationMemberRepository;
import com.korur.oba.shrine.organization.repository.OrganizationRepository;
import com.korur.oba.shrine.organization.validator.OrganizationValidator;

@ExtendWith(MockitoExtension.class)
class OrganizationQueryServiceImplUnitTest {

    @Mock
    private OrganizationMemberRepository organizationMemberRepository;
    @Mock
    private OrganizationRepository organizationRepository;
    @Mock
    private OrganizationMapper organizationMapper;
    @Mock
    private OrganizationValidator organizationValidator;
    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private OrganizationQueryServiceImpl service;

    @Nested
    @DisplayName("lockOrganization: holding an organization still while a limit is counted")
    class LockOrganization {

        @Test
        @DisplayName("The organization row is locked for the rest of the caller's transaction")
        void organization_locksItsRow() {
            // Arrange: an organization whose rows a write is about to count.
            UUID organizationId = UUID.randomUUID();

            // Act: the write locks the organization.
            service.lockOrganization(organizationId);

            // Assert: the organization's row is locked in the database.
            verify(organizationRepository).lockById(organizationId);
        }
    }
}
