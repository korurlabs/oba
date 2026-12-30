package com.korur.oba.apps.skills.lesson.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Clock;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.delivery.DeliveryProposalProperties;
import com.korur.oba.apps.skills.identity.helper.UserAccessHelper;
import com.korur.oba.apps.skills.identity.service.OrganizationAccessQueryService;
import com.korur.oba.apps.skills.identity.service.SkillsUserQueryService;
import com.korur.oba.apps.skills.lesson.dto.request.LessonDecisionRequest;
import com.korur.oba.apps.skills.lesson.dto.request.LessonDeliveryRequest;
import com.korur.oba.apps.skills.lesson.dto.request.LessonRequest;
import com.korur.oba.apps.skills.lesson.entity.Lesson;
import com.korur.oba.apps.skills.lesson.enums.LessonDecision;
import com.korur.oba.apps.skills.lesson.enums.LessonStatus;
import com.korur.oba.apps.skills.lesson.helper.LessonDeliveryRateLimiter;
import com.korur.oba.apps.skills.lesson.mapper.LessonMapper;
import com.korur.oba.apps.skills.lesson.repository.LessonEvidenceRepository;
import com.korur.oba.apps.skills.lesson.repository.LessonRepository;
import com.korur.oba.apps.skills.lesson.service.LessonQueryService;
import com.korur.oba.apps.skills.lesson.validator.LessonValidator;
import com.korur.oba.apps.skills.machine.dto.MachinePrincipal;
import com.korur.oba.apps.skills.repository.service.RepositoryQueryService;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.validator.AgentValidator;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * Runs the lesson changes through the real {@link AgentValidator}. An agent adds lessons only through
 * its machine token, where every lesson waits as PROPOSED for a person; it never writes one in the
 * web app, rewrites or removes one, or decides on one, since a decision lets a lesson reach every
 * later session.
 */
@ExtendWith(MockitoExtension.class)
class LessonServiceImplUnitAgentTest {

    @Mock
    private LessonRepository lessonRepository;
    @Mock
    private LessonEvidenceRepository lessonEvidenceRepository;
    @Mock
    private LessonQueryService lessonQueryService;
    @Mock
    private OrganizationAccessQueryService organizationAccessQueryService;
    @Mock
    private UserAccessHelper userAccessHelper;
    @Mock
    private UserQueryService userQueryService;
    @Mock
    private LessonValidator lessonValidator;

    private LessonServiceImpl lessonService;

    private final UUID organizationId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        LoggingService loggingService = new LoggingService();
        lessonService = new LessonServiceImpl(lessonRepository, lessonEvidenceRepository, lessonQueryService,
                mock(RepositoryQueryService.class), organizationAccessQueryService, userAccessHelper,
                new AgentValidator(userQueryService, loggingService), lessonValidator,
                new LessonMapper(mock(RepositoryQueryService.class), mock(SkillsUserQueryService.class),
                        new DeliveryProposalProperties("https://app.example.com")), mock(LessonDeliveryRateLimiter.class),
                loggingService, Clock.systemUTC());
    }

    @Test
    void create_agentCaller_throwsForbiddenAndSavesNothing() {
        User agent = user(UserKind.AGENT);

        ForbiddenException exception = assertThrows(ForbiddenException.class, () -> lessonService.create(
                agent, organizationId, new LessonRequest("Title", "Body", null)));

        assertEquals("AGT_SEC_002", exception.getErrorCode());
        assertEquals("SKILLS_LESSON_CREATE", exception.getErrorValues().get("action"));
        verifyNoInteractions(lessonRepository);
    }

    @Test
    void create_agentThroughItsMachineToken_savesTheLessonAsProposed() {
        // Arrange
        User agent = user(UserKind.AGENT);
        MachinePrincipal principal = new MachinePrincipal(organizationId, agent.getId(), UUID.randomUUID(),
                UUID.randomUUID(), "cloud");
        LessonDeliveryRequest request = new LessonDeliveryRequest("git@github.com:example/repo.git", "Title", "Body",
                true, null, null, null, null);
        when(lessonQueryService.getActingUser(principal)).thenReturn(agent);
        when(lessonRepository.save(any(Lesson.class))).thenAnswer(invocation -> {
            Lesson lesson = invocation.getArgument(0);
            lesson.setId(UUID.randomUUID());
            return lesson;
        });

        // Act
        lessonService.create(principal, request);

        // Assert: the agent's lesson waits for a person, whatever role its token's user has.
        ArgumentCaptor<Lesson> saved = ArgumentCaptor.forClass(Lesson.class);
        verify(lessonRepository).save(saved.capture());
        assertEquals(LessonStatus.PROPOSED, saved.getValue().getStatus());
        assertEquals(agent.getId(), saved.getValue().getUserId());
        verifyNoInteractions(organizationAccessQueryService, lessonEvidenceRepository);
    }

    @Test
    void update_agentCaller_throwsForbiddenAndChangesNothing() {
        User agent = user(UserKind.AGENT);

        ForbiddenException exception = assertThrows(ForbiddenException.class, () -> lessonService.update(
                agent, organizationId, UUID.randomUUID(), new LessonRequest("Title", "Body", null)));

        assertEquals("AGT_SEC_002", exception.getErrorCode());
        verifyNoInteractions(lessonQueryService, lessonRepository, userAccessHelper);
    }

    @Test
    void update_personCaller_savesTheLesson() {
        User person = user(UserKind.HUMAN);
        Lesson lesson = lessonOf(person);
        when(lessonQueryService.getEntity(organizationId, lesson.getId())).thenReturn(lesson);
        when(organizationAccessQueryService.verifyTenantAccess(person, organizationId))
                .thenReturn(OrganizationMember.builder().role(OrganizationMemberRole.MEMBER).build());
        when(lessonRepository.saveAndFlush(lesson)).thenReturn(lesson);

        lessonService.update(person, organizationId, lesson.getId(), new LessonRequest("Title", "Body", null));

        verify(userAccessHelper).requireAdminOrSelf(person, organizationId, person.getId());
        verify(lessonRepository).saveAndFlush(lesson);
    }

    @Test
    void decide_agentCaller_throwsForbiddenAndDecidesNothing() {
        User agent = user(UserKind.AGENT);

        ForbiddenException exception = assertThrows(ForbiddenException.class, () -> lessonService.decide(
                agent, organizationId, UUID.randomUUID(), new LessonDecisionRequest(LessonDecision.APPROVE, null)));

        assertEquals("AGT_SEC_002", exception.getErrorCode());
        assertEquals("LESSON_DECIDE", exception.getErrorValues().get("action"));
        verifyNoInteractions(lessonQueryService, lessonRepository, userAccessHelper, lessonValidator);
    }

    @Test
    void delete_agentCaller_throwsForbiddenAndDeletesNothing() {
        User agent = user(UserKind.AGENT);

        ForbiddenException exception = assertThrows(ForbiddenException.class,
                () -> lessonService.delete(agent, organizationId, UUID.randomUUID()));

        assertEquals("AGT_SEC_002", exception.getErrorCode());
        verifyNoInteractions(lessonRepository, userAccessHelper);
    }

    @Test
    void delete_agentThroughItsMachineToken_throwsForbiddenAndDeletesNothing() {
        User agent = user(UserKind.AGENT);
        MachinePrincipal principal = new MachinePrincipal(organizationId, agent.getId(), UUID.randomUUID(),
                UUID.randomUUID(), "cloud");
        when(lessonQueryService.getActingUser(principal)).thenReturn(agent);

        ForbiddenException exception = assertThrows(ForbiddenException.class,
                () -> lessonService.delete(principal, UUID.randomUUID()));

        assertEquals("AGT_SEC_002", exception.getErrorCode());
        verify(lessonRepository, never()).delete(any(Lesson.class));
    }

    @Test
    void delete_personCaller_deletesTheLesson() {
        User person = user(UserKind.HUMAN);
        Lesson lesson = lessonOf(person);
        when(lessonQueryService.getEntity(organizationId, lesson.getId())).thenReturn(lesson);

        lessonService.delete(person, organizationId, lesson.getId());

        verify(lessonRepository).delete(lesson);
    }

    private Lesson lessonOf(User owner) {
        Lesson lesson = Lesson.builder().organizationId(organizationId).userId(owner.getId())
                .status(LessonStatus.APPROVED).build();
        lesson.setId(UUID.randomUUID());
        return lesson;
    }

    private static User user(UserKind kind) {
        return User.builder().id(UUID.randomUUID()).kind(kind).build();
    }
}
