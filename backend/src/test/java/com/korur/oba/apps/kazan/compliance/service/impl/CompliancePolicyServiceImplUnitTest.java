package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.CompliancePolicyCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.CompliancePolicyUpdateRequest;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.CompliancePolicy;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceLinkSetReplacer;
import com.korur.oba.apps.kazan.compliance.mapper.CompliancePolicyMapper;
import com.korur.oba.apps.kazan.compliance.mapper.CompliancePolicyMapperHelper;
import com.korur.oba.apps.kazan.compliance.repository.CompliancePolicyRepository;
import com.korur.oba.apps.kazan.compliance.service.CompliancePolicyQueryService;
import com.korur.oba.apps.kazan.compliance.validator.CompliancePolicyValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.keysequence.enums.KeySequenceKind;
import com.korur.oba.shrine.keysequence.service.KeySequenceQueryService;
import com.korur.oba.shrine.keysequence.service.KeySequenceService;
import com.korur.oba.shrine.mention.dto.internal.MentionSyncCommand;
import com.korur.oba.shrine.mention.enums.MentionEntityType;
import com.korur.oba.shrine.mention.service.MentionService;

/**
 * Purpose:
 * Pins the policy writes: a new policy gets its number and key before its first flush, an edit keeps the key and
 * number, every write that names a version is refused when the policy changed since, and a delete is a soft delete.
 *
 * Bigger picture:
 * The policy register is what an organization presents for the ISO/IEC 27001 policy requirements, so a refused write
 * must not use up a number, and a deleted policy stays in the database for the records that cite it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-22
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Writing compliance policies")
class CompliancePolicyServiceImplUnitTest {

    // The organization that owns the policies.
    private final UUID organizationId = UUID.randomUUID();

    // The admin who writes the policy.
    private final User user = User.builder().id(UUID.randomUUID()).build();

    // The member a create names as owner, and who owns the stored policy.
    private final UUID ownerId = UUID.randomUUID();

    // The member an edit names as the new owner.
    private final UUID newOwnerId = UUID.randomUUID();

    // A control of the organization that the requests link.
    private final ComplianceControl control = ComplianceControl.builder().id(UUID.randomUUID())
            .organizationId(organizationId).number(1).key("KCTL-1").name("Access control").build();

    // Saves and soft deletes the policies.
    @Mock
    private CompliancePolicyRepository policyRepository;

    // Finds the policy, checks the version and the controls.
    @Mock
    private CompliancePolicyValidator policyValidator;

    // Builds the answer after the write.
    @Mock
    private CompliancePolicyQueryService policyQueryService;

    // Issues the next policy number.
    @Mock
    private KeySequenceService settingService;

    // Reads the policy key prefix.
    @Mock
    private KeySequenceQueryService settingQueryService;

    // Records each write.
    @Mock
    private LoggingService loggingService;

    // Stores who a policy text mentions.
    @Mock
    private MentionService mentionService;

    // The service under test, built with the real generated mapper and the real mapper helper.
    private CompliancePolicyServiceImpl service;

    /**
     * Purpose:
     * Builds the service with the real policy mapper and mapper helper, and lets a save answer the policy it was
     * given.
     *
     * Bigger picture:
     * The real mapper keeps the test honest about which request field lands on the policy, and the real helper about
     * which controls a write links.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-22
     */
    @BeforeEach
    void setUp() {
        service = new CompliancePolicyServiceImpl(policyRepository, Mappers.getMapper(CompliancePolicyMapper.class),
                policyValidator, new CompliancePolicyMapperHelper(policyValidator, new ComplianceLinkSetReplacer()),
                policyQueryService, settingService, settingQueryService, loggingService, mentionService);
        lenient().when(policyRepository.saveAndFlush(any(CompliancePolicy.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    /**
     * Purpose:
     * Builds a create request linked to the test control.
     *
     * Bigger picture:
     * Tests vary only the texts, the fields the cleaning rule reads; the owner is always the test owner.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-19
     * @param title the policy title as sent
     * @param body the policy text as sent
     * @return the policy create request
     */
    private CompliancePolicyCreateRequest aCreateRequest(String title, String body) {
        return new CompliancePolicyCreateRequest(title, ownerId, body, List.of(control.getId()));
    }

    /**
     * Purpose:
     * Builds an update request with new texts and the given controls, based on the given version.
     *
     * Bigger picture:
     * An update carries the full control list, which replaces the stored links, and names the version it was edited
     * against.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param controlIds the controls the policy must back after the update
     * @param version the policy version the edit is based on
     * @return the policy update request
     */
    private CompliancePolicyUpdateRequest anUpdateRequest(List<UUID> controlIds, long version) {
        return new CompliancePolicyUpdateRequest("Access policy", newOwnerId, "## New text", controlIds, version);
    }

    /**
     * Purpose:
     * Builds a stored policy KPOL-03 at version 2, backing the given controls.
     *
     * Bigger picture:
     * Update and delete start from a policy that already exists, so it is in force.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param controls the controls the stored policy backs
     * @return the stored policy
     */
    private CompliancePolicy aStoredPolicy(ComplianceControl... controls) {
        return CompliancePolicy.builder().id(UUID.randomUUID()).organizationId(organizationId).number(3)
                .key("KPOL-03").title("Old title").ownerId(ownerId).body("## Old text").createdById(UUID.randomUUID())
                .version(2L).controls(new HashSet<>(Set.of(controls))).build();
    }

    /**
     * Purpose:
     * Captures the one policy handed to the save.
     *
     * Bigger picture:
     * The service builds or changes the entity itself, so the test reads it back from the save.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @return the saved policy
     */
    private CompliancePolicy theSavedPolicy() {
        ArgumentCaptor<CompliancePolicy> savedPolicy = ArgumentCaptor.forClass(CompliancePolicy.class);
        verify(policyRepository).saveAndFlush(savedPolicy.capture());
        return savedPolicy.getValue();
    }

    // The sync a save of the policy by the admin asks for.
    private MentionSyncCommand aPolicySync(CompliancePolicy policy) {
        return new MentionSyncCommand(organizationId, MentionEntityType.COMPLIANCE_POLICY, policy.getId(),
                user.getId(), policy.getBody(), List.of(), Set.of());
    }

    /**
     * Purpose:
     * Pins how {@link CompliancePolicyServiceImpl#createPolicy} records a new policy.
     *
     * Bigger picture:
     * A create is the only write that issues a number, so the order of the checks and the counter matters most here.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     */
    @Nested
    @DisplayName("Recording a new policy")
    class CreatePolicy {

        /**
         * Purpose:
         * Pins that a valid create checks the controls, then takes number 7 and key KPOL-07, links the control and
         * records the creator, all before the flush.
         *
         * Bigger picture:
         * Number and key are required columns, so they must be set before the first flush, and the checks come
         * first so a refused policy takes no number.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("A valid policy is checked first, then numbered and keyed before its first flush")
        void validRequest_checksTheControlsAndIssuesTheKeyBeforeTheFlush() {
            // Arrange: the control belongs to the organization, the next policy number is 7 and the prefix is KPOL.
            when(policyValidator.ensureControlsExist(organizationId, List.of(control.getId())))
                    .thenReturn(List.of(control));
            when(settingService.nextNumber(organizationId, KeySequenceKind.POLICY)).thenReturn(7);
            when(settingQueryService.getPrefix(organizationId, KeySequenceKind.POLICY)).thenReturn("KPOL");

            // Act: the admin records a policy.
            service.createPolicy(user, organizationId, aCreateRequest("Access policy", "## Purpose"));

            // Assert
            // The policy is KPOL-07 of the organization, backs the control, created and edited by the admin.
            CompliancePolicy policy = theSavedPolicy();
            assertThat(policy.getOrganizationId()).isEqualTo(organizationId);
            assertThat(policy.getNumber()).isEqualTo(7);
            assertThat(policy.getKey()).isEqualTo("KPOL-07");
            assertThat(policy.getOwnerId()).isEqualTo(ownerId);
            assertThat(policy.getControls()).containsExactly(control);
            assertThat(policy.getCreatedById()).isEqualTo(user.getId());
            assertThat(policy.getUpdatedById()).isEqualTo(user.getId());
            // The owner and control checks ran before the number was issued, the policy was saved and answered.
            InOrder writeOrder = inOrder(policyValidator, settingService, policyRepository, policyQueryService);
            writeOrder.verify(policyValidator).ensureOwnerIsMember(organizationId, ownerId);
            writeOrder.verify(policyValidator).ensureControlsExist(organizationId, List.of(control.getId()));
            writeOrder.verify(settingService).nextNumber(organizationId, KeySequenceKind.POLICY);
            writeOrder.verify(policyRepository).saveAndFlush(policy);
            writeOrder.verify(policyQueryService).toDetailResponse(organizationId, policy);
        }

        /**
         * Purpose:
         * Pins that a control outside the organization refuses the create before a number is issued.
         *
         * Bigger picture:
         * A policy never backs another organization's control, and a gap in the numbers would look like a deleted
         * policy in an audit.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("A control outside the organization is refused before a number is issued")
        void foreignControl_isRefusedBeforeANumberIsIssued() {
            // Arrange: the control is no control of the organization.
            when(policyValidator.ensureControlsExist(organizationId, List.of(control.getId()))).thenThrow(
                    new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_CONTROL_NOT_FOUND, Map.of()));

            // Act and Assert: the create is refused as invalid.
            assertThatThrownBy(() -> service.createPolicy(user, organizationId,
                    aCreateRequest("Access policy", "## Purpose"))).isInstanceOf(ValidationException.class);

            // Assert: no number was issued and nothing was saved.
            verify(settingService, never()).nextNumber(organizationId, KeySequenceKind.POLICY);
            verify(policyRepository, never()).saveAndFlush(any());
        }

        /**
         * Purpose:
         * Pins that an owner who is no active member refuses the create before a number is issued.
         *
         * Bigger picture:
         * A policy is owned by someone accountable in the organization, and a refused policy takes no number.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-19
         * @updated 2026-12-19
         */
        @Test
        @DisplayName("An owner who is no active member is refused before a number is issued")
        void ownerNotMember_isRefusedBeforeANumberIsIssued() {
            // Arrange: the owner is no active member of the organization.
            doThrow(new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_POLICY_OWNER_NOT_MEMBER, Map.of()))
                    .when(policyValidator).ensureOwnerIsMember(organizationId, ownerId);

            // Act and Assert: the create is refused as invalid.
            assertThatThrownBy(() -> service.createPolicy(user, organizationId,
                    aCreateRequest("Access policy", "## Purpose"))).isInstanceOf(ValidationException.class);

            // Assert: no number was issued and nothing was saved.
            verify(settingService, never()).nextNumber(organizationId, KeySequenceKind.POLICY);
            verify(policyRepository, never()).saveAndFlush(any());
        }

        /**
         * Purpose:
         * Pins that a create strips the title and keeps the text as sent.
         *
         * Bigger picture:
         * The register shows the title, so stray whitespace must not reach it; the Markdown text keeps its whitespace.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-19
         */
        @Test
        @DisplayName("The title is stripped, the policy text is kept as sent")
        void paddedTexts_stripsTheTitleAndKeepsTheText() {
            // Arrange: the control belongs to the organization and the prefix is KPOL.
            when(policyValidator.ensureControlsExist(organizationId, List.of(control.getId())))
                    .thenReturn(List.of(control));
            when(settingQueryService.getPrefix(organizationId, KeySequenceKind.POLICY)).thenReturn("KPOL");

            // Act: the admin records a policy with padded texts.
            service.createPolicy(user, organizationId, aCreateRequest("  Access policy  ", "  ## Purpose\n"));

            // Assert: the title is stripped, the text is stored exactly as sent.
            CompliancePolicy policy = theSavedPolicy();
            assertThat(policy.getTitle()).isEqualTo("Access policy");
            assertThat(policy.getBody()).isEqualTo("  ## Purpose\n");
        }

        @Test
        @DisplayName("A new policy syncs the mentions of its text after the policy is flushed")
        void validRequest_syncsTheTextAfterTheFlush() {
            // Arrange: the flush gives the policy its ID.
            when(policyRepository.saveAndFlush(any(CompliancePolicy.class))).thenAnswer(invocation -> {
                CompliancePolicy saved = invocation.getArgument(0);
                saved.setId(UUID.randomUUID());
                return saved;
            });

            // Act: the admin records a policy.
            service.createPolicy(user, organizationId, aCreateRequest("Access policy", "## Purpose"));

            // Assert: the sync names the stored policy and follows its flush.
            CompliancePolicy policy = theSavedPolicy();
            assertThat(policy.getId()).isNotNull();
            InOrder order = inOrder(policyRepository, mentionService);
            order.verify(policyRepository).saveAndFlush(policy);
            order.verify(mentionService).syncMentions(aPolicySync(policy));
        }
    }

    /**
     * Purpose:
     * Pins how {@link CompliancePolicyServiceImpl#updatePolicy} edits a policy.
     *
     * Bigger picture:
     * An edit overwrites the text and replaces the controls, but never the key or number.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     */
    @Nested
    @DisplayName("Editing a policy")
    class UpdatePolicy {

        /**
         * Purpose:
         * Pins that an edit overwrites the fields and the text, records the editor and keeps key, number and
         * creator.
         *
         * Bigger picture:
         * The policy text is overwritten in place; number and key identify the policy in audit records.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("An edit overwrites the fields and text and keeps the key, the number and the creator")
        void edit_overwritesTheFieldsAndKeepsTheIdentity() {
            // Arrange: the stored policy KPOL-03 is the one the admin read.
            CompliancePolicy storedPolicy = aStoredPolicy();
            UUID creator = storedPolicy.getCreatedById();
            when(policyValidator.ensurePolicyExists(organizationId, storedPolicy.getId())).thenReturn(storedPolicy);

            // Act: the admin saves a new title, owner and text.
            service.updatePolicy(user, organizationId, storedPolicy.getId(), anUpdateRequest(List.of(), 2L));

            // Assert: the new fields are stored, identity and creator stay, and the admin is the last editor.
            CompliancePolicy policy = theSavedPolicy();
            assertThat(policy.getTitle()).isEqualTo("Access policy");
            assertThat(policy.getOwnerId()).isEqualTo(newOwnerId);
            assertThat(policy.getBody()).isEqualTo("## New text");
            assertThat(policy.getKey()).isEqualTo("KPOL-03");
            assertThat(policy.getNumber()).isEqualTo(3);
            assertThat(policy.getCreatedById()).isEqualTo(creator);
            assertThat(policy.getUpdatedById()).isEqualTo(user.getId());
            verify(policyValidator).ensureVersion(organizationId, storedPolicy, 2L);
        }

        /**
         * Purpose:
         * Pins that the control list of an edit replaces the stored controls.
         *
         * Bigger picture:
         * The list is a full set, not a delta, so a control missing from it is unlinked.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("The controls of an edit replace the stored controls")
        void newControlList_replacesTheStoredControls() {
            // Arrange: the stored policy backs one control; the edit names another control of the organization.
            ComplianceControl otherControl = ComplianceControl.builder().id(UUID.randomUUID())
                    .organizationId(organizationId).number(2).key("KCTL-2").name("Backup").build();
            CompliancePolicy storedPolicy = aStoredPolicy(control);
            when(policyValidator.ensurePolicyExists(organizationId, storedPolicy.getId())).thenReturn(storedPolicy);
            when(policyValidator.ensureControlsExist(organizationId, List.of(otherControl.getId())))
                    .thenReturn(List.of(otherControl));

            // Act: the admin saves the policy with only the other control.
            service.updatePolicy(user, organizationId, storedPolicy.getId(),
                    anUpdateRequest(List.of(otherControl.getId()), 2L));

            // Assert: the policy backs only the other control.
            assertThat(theSavedPolicy().getControls()).containsExactly(otherControl);
        }

        @Test
        @DisplayName("An edit syncs the mentions of the new text after the policy is flushed")
        void edit_syncsTheNewTextAfterTheFlush() {
            // Arrange: the stored policy is the one the admin read.
            CompliancePolicy storedPolicy = aStoredPolicy();
            when(policyValidator.ensurePolicyExists(organizationId, storedPolicy.getId())).thenReturn(storedPolicy);

            // Act: the admin saves a new text.
            service.updatePolicy(user, organizationId, storedPolicy.getId(), anUpdateRequest(List.of(), 2L));

            // Assert: the sync carries the new text and follows the flush.
            assertThat(storedPolicy.getBody()).isEqualTo("## New text");
            InOrder order = inOrder(policyRepository, mentionService);
            order.verify(policyRepository).saveAndFlush(storedPolicy);
            order.verify(mentionService).syncMentions(aPolicySync(storedPolicy));
        }

        /**
         * Purpose:
         * Pins that an edit based on an older version is refused before anything on the policy changes.
         *
         * Bigger picture:
         * Two admins may edit the same policy; the later save must not overwrite the earlier one unseen.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("An edit based on an older version is refused and nothing changes")
        void staleVersion_isRefusedAndNothingChanges() {
            // Arrange: the policy changed since the admin read version 1.
            CompliancePolicy storedPolicy = aStoredPolicy();
            when(policyValidator.ensurePolicyExists(organizationId, storedPolicy.getId())).thenReturn(storedPolicy);
            doThrow(new ConflictException(ExceptionDomainKazanError.STA_COMPLIANCE_POLICY_VERSION_OUTDATED, Map.of()))
                    .when(policyValidator).ensureVersion(organizationId, storedPolicy, 1L);

            // Act and Assert: the edit is refused as a conflict.
            assertThatThrownBy(() -> service.updatePolicy(user, organizationId, storedPolicy.getId(),
                    anUpdateRequest(List.of(), 1L))).isInstanceOf(ConflictException.class);

            // Assert: the text is untouched and nothing was saved.
            assertThat(storedPolicy.getBody()).isEqualTo("## Old text");
            verify(policyRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("An edit based on an older version syncs no mentions")
        void staleVersion_syncsNothing() {
            // Arrange: the policy changed since the admin read version 1.
            CompliancePolicy storedPolicy = aStoredPolicy();
            when(policyValidator.ensurePolicyExists(organizationId, storedPolicy.getId())).thenReturn(storedPolicy);
            doThrow(new ConflictException(ExceptionDomainKazanError.STA_COMPLIANCE_POLICY_VERSION_OUTDATED, Map.of()))
                    .when(policyValidator).ensureVersion(organizationId, storedPolicy, 1L);

            // Act and Assert: the edit is refused and no sync is asked for.
            assertThatThrownBy(() -> service.updatePolicy(user, organizationId, storedPolicy.getId(),
                    anUpdateRequest(List.of(), 1L))).isInstanceOf(ConflictException.class);
            verifyNoInteractions(mentionService);
        }

        /**
         * Purpose:
         * Pins that an edit naming an owner who is no active member is refused and nothing is saved.
         *
         * Bigger picture:
         * Every save checks the owner, so a policy whose owner left is saved again only with a new owner.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-19
         * @updated 2026-12-19
         */
        @Test
        @DisplayName("An edit naming an owner who is no active member is refused and nothing is saved")
        void ownerNotMember_isRefusedAndNothingIsSaved() {
            // Arrange: the stored policy is current, but the new owner is no active member of the organization.
            CompliancePolicy storedPolicy = aStoredPolicy();
            when(policyValidator.ensurePolicyExists(organizationId, storedPolicy.getId())).thenReturn(storedPolicy);
            doThrow(new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_POLICY_OWNER_NOT_MEMBER, Map.of()))
                    .when(policyValidator).ensureOwnerIsMember(organizationId, newOwnerId);

            // Act and Assert: the edit is refused as invalid.
            assertThatThrownBy(() -> service.updatePolicy(user, organizationId, storedPolicy.getId(),
                    anUpdateRequest(List.of(), 2L))).isInstanceOf(ValidationException.class);

            // Assert: nothing was saved.
            verify(policyRepository, never()).saveAndFlush(any());
        }
    }

    /**
     * Purpose:
     * Pins how {@link CompliancePolicyServiceImpl#deletePolicy} removes a policy.
     *
     * Bigger picture:
     * A policy no longer in force is soft deleted, so its row and links stay for the records that cite it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     */
    @Nested
    @DisplayName("Deleting a policy")
    class DeletePolicy {

        /**
         * Purpose:
         * Pins that a delete marks only the policy deleted, without a JPA delete of its links.
         *
         * Bigger picture:
         * A JPA delete would also remove the join rows the policy owns.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("A delete marks only the policy deleted and keeps its links")
        void delete_softDeletesOnlyThePolicy() {
            // Arrange: the policy exists in the organization.
            CompliancePolicy storedPolicy = aStoredPolicy(control);
            when(policyValidator.ensurePolicyExists(organizationId, storedPolicy.getId())).thenReturn(storedPolicy);

            // Act: the admin deletes the policy.
            service.deletePolicy(user, organizationId, storedPolicy.getId());

            // Assert: only the policy row was marked deleted; no entity delete ran.
            verify(policyRepository).deleteByIdWithoutRelations(storedPolicy.getId());
            verify(policyRepository, never()).delete(any(CompliancePolicy.class));
        }

        @Test
        @DisplayName("A delete syncs no mentions, so the stored rows stay")
        void delete_syncsNothing() {
            // Arrange: the policy exists in the organization.
            CompliancePolicy storedPolicy = aStoredPolicy();
            when(policyValidator.ensurePolicyExists(organizationId, storedPolicy.getId())).thenReturn(storedPolicy);

            // Act: the admin deletes the policy.
            service.deletePolicy(user, organizationId, storedPolicy.getId());

            // Assert: no mention sync is asked for.
            verifyNoInteractions(mentionService);
        }

        /**
         * Purpose:
         * Pins that a policy the organization does not have is refused and nothing is deleted.
         *
         * Bigger picture:
         * Another organization's policy reads as missing, so a delete can never reach it.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         */
        @Test
        @DisplayName("A policy the organization does not have is refused and nothing is deleted")
        void unknownPolicy_isRefusedAndNothingIsDeleted() {
            // Arrange: the organization has no policy with this ID.
            UUID unknownPolicy = UUID.randomUUID();
            when(policyValidator.ensurePolicyExists(organizationId, unknownPolicy)).thenThrow(
                    new NotFoundException(ExceptionDomainKazanError.NOT_COMPLIANCE_POLICY_FOUND, Map.of()));

            // Act and Assert: the delete is refused as not found.
            assertThatThrownBy(() -> service.deletePolicy(user, organizationId, unknownPolicy))
                    .isInstanceOf(NotFoundException.class);

            // Assert: nothing was deleted.
            verify(policyRepository, never()).deleteByIdWithoutRelations(any());
        }
    }
}
