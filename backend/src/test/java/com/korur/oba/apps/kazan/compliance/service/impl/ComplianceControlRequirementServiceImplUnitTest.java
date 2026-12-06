package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlRequirementUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceControlRequirementResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceFramework;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRequirement;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceControlMapperHelper;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceFrameworkMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceAssetValidator;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceControlValidator;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceFrameworkValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Pins how {@link ComplianceControlRequirementServiceImpl} replaces the requirements a
 * control serves within one framework.
 *
 * Bigger picture:
 * One control counts for every framework it satisfies. Replacing its links for one
 * framework must leave the links to other frameworks alone, ignore duplicate ids, and
 * refuse a control of another organization.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@ExtendWith(MockitoExtension.class)
class ComplianceControlRequirementServiceImplUnitTest {

    // The framework key the requests name.
    private static final String ISO = "ISO27001:2022";

    // The organization that owns the control.
    private final UUID organizationId = UUID.randomUUID();

    // The control whose links are replaced.
    private final UUID controlId = UUID.randomUUID();

    // The admin who replaces the links.
    private final User user = User.builder().id(UUID.randomUUID()).build();

    // The framework whose links the requests replace.
    private final ComplianceFramework iso = ComplianceFramework.builder().id(UUID.randomUUID()).key(ISO).build();

    // A second framework whose links must survive.
    private final ComplianceFramework other = ComplianceFramework.builder().id(UUID.randomUUID()).key("T-1").build();

    // Verified to save the control after its links change.
    @Mock
    private ComplianceControlRepository controlRepository;

    // Resolves and locks the organization's control.
    @Mock
    private ComplianceControlValidator controlValidator;

    // Resolves the framework and checks that every requirement belongs to it.
    @Mock
    private ComplianceFrameworkValidator frameworkValidator;

    // Needed to build the real mapper helper; a requirement replace never resolves an asset.
    @Mock
    private ComplianceAssetValidator assetValidator;

    // Maps the new links to the response.
    @Mock
    private ComplianceFrameworkMapper frameworkMapper;

    // Absorbs the service logs.
    @Mock
    private LoggingService loggingService;

    // The service under test, with a real mapper helper over the mocked validator and every other collaborator mocked.
    private ComplianceControlRequirementServiceImpl service;

    // Linked before, left out of the request: must be unlinked.
    private ComplianceRequirement dropped;

    // Linked before and named again: must stay.
    private ComplianceRequirement kept;

    // Not linked before, named in the request: must be linked.
    private ComplianceRequirement added;

    // Linked through the other framework: must survive any request for ISO.
    private ComplianceRequirement otherFramework;

    // The control, linked to dropped, kept and otherFramework before each test.
    private ComplianceControl control;

    /**
     * Purpose:
     * Builds the service, the requirements and a control linked to dropped, kept and otherFramework.
     *
     * Bigger picture:
     * Gives every test the same starting links, so each one shows only what the replace changes.
     * The mapper helper is real, so the tests pin the links the endpoint ends up with, not the calls.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @BeforeEach
    void setUp() {
        service = new ComplianceControlRequirementServiceImpl(controlRepository, controlValidator, frameworkValidator,
                new ComplianceControlMapperHelper(frameworkValidator, assetValidator), frameworkMapper, loggingService);
        dropped = requirement(iso);
        kept = requirement(iso);
        added = requirement(iso);
        otherFramework = requirement(other);
        control = ComplianceControl.builder().id(controlId).organizationId(organizationId).build();
        control.getRequirements().add(dropped);
        control.getRequirements().add(kept);
        control.getRequirements().add(otherFramework);
    }

    /**
     * Purpose:
     * Checks that a request for one framework replaces that framework's links, collapses
     * duplicate ids, keeps the other framework's link, saves, and returns the mapped links.
     *
     * Bigger picture:
     * A link edit made in the ISO/IEC 27001 view must never remove the evidence a control gives for another framework.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void replace_swapsTheFrameworksLinksAndLeavesOtherFrameworks() {
        ComplianceControlRequirementUpdateRequest request = new ComplianceControlRequirementUpdateRequest(ISO,
                List.of(kept.getId(), added.getId(), kept.getId()), 5L);
        List<ComplianceControlRequirementResponse> responses = List.of();
        when(controlValidator.ensureControlExistsForUpdate(organizationId, controlId)).thenReturn(control);
        when(frameworkValidator.ensureFrameworkExists(ISO)).thenReturn(iso);
        when(frameworkValidator.ensureRequirementsInFramework(iso, Set.of(kept.getId(), added.getId()), controlId,
                organizationId)).thenReturn(List.of(kept, added));
        when(frameworkMapper.toControlRequirementResponses(List.of(kept, added))).thenReturn(responses);

        List<ComplianceControlRequirementResponse> result = service.setControlRequirements(user, organizationId,
                controlId, request);

        assertThat(result).isSameAs(responses);
        assertThat(control.getRequirements()).containsExactlyInAnyOrder(kept, added, otherFramework);
        verify(controlValidator).ensureVersion(organizationId, control, 5L);
        verify(controlRepository).save(control);
    }

    /**
     * Purpose:
     * Checks that an empty list unlinks every requirement of the named framework and nothing else.
     *
     * Bigger picture:
     * Clearing a control for one framework is a valid edit and must not touch other frameworks.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void emptyList_unlinksOnlyTheNamedFramework() {
        when(controlValidator.ensureControlExistsForUpdate(organizationId, controlId)).thenReturn(control);
        when(frameworkValidator.ensureFrameworkExists(ISO)).thenReturn(iso);
        when(frameworkValidator.ensureRequirementsInFramework(iso, Set.of(), controlId, organizationId))
                .thenReturn(List.of());

        service.setControlRequirements(user, organizationId, controlId,
                new ComplianceControlRequirementUpdateRequest(ISO, List.of(), 0L));

        assertThat(control.getRequirements()).containsExactly(otherFramework);
        verify(controlRepository).save(control);
    }

    /**
     * Purpose:
     * Checks that a control of another organization fails with not found and nothing is saved.
     *
     * Bigger picture:
     * Tenant isolation: an organization can never change or probe another organization's controls.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void controlOfAnotherOrganization_throwsNotFoundAndSavesNothing() {
        when(controlValidator.ensureControlExistsForUpdate(organizationId, controlId)).thenThrow(
                new NotFoundException(ExceptionDomainKazanError.NOT_CONTROL_FOUND, Map.of("controlId", controlId)));

        assertThatThrownBy(() -> service.setControlRequirements(user, organizationId, controlId,
                new ComplianceControlRequirementUpdateRequest(ISO, List.of(added.getId()), 0L)))
                .isInstanceOf(NotFoundException.class);

        verify(controlRepository, never()).save(any());
    }

    /**
     * Purpose:
     * Checks that a replace based on another version than the stored one is refused before
     * the framework is read, and no link changes or is saved.
     *
     * Bigger picture:
     * Two admins who opened the same control must not silently replace each other's links.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void staleVersion_throwsConflictAndChangesNoLink() {
        when(controlValidator.ensureControlExistsForUpdate(organizationId, controlId)).thenReturn(control);
        doThrow(new ConflictException(ExceptionDomainKazanError.STA_COMPLIANCE_CONTROL_VERSION_OUTDATED,
                Map.of("version", 2L))).when(controlValidator).ensureVersion(organizationId, control, 1L);

        assertThatThrownBy(() -> service.setControlRequirements(user, organizationId, controlId,
                new ComplianceControlRequirementUpdateRequest(ISO, List.of(added.getId()), 1L)))
                .isInstanceOf(ConflictException.class);

        assertThat(control.getRequirements()).containsExactlyInAnyOrder(dropped, kept, otherFramework);
        verify(frameworkValidator, never()).ensureFrameworkExists(any());
        verify(controlRepository, never()).save(any());
    }

    /**
     * Purpose:
     * Builds a requirement of the given framework.
     *
     * Bigger picture:
     * The replace logic tells requirements apart by framework, so that is the only relation set.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param framework the framework the requirement belongs to
     * @return a requirement with an id and its framework
     */
    private static ComplianceRequirement requirement(ComplianceFramework framework) {
        return ComplianceRequirement.builder().id(UUID.randomUUID()).frameworkId(framework.getId()).build();
    }
}
