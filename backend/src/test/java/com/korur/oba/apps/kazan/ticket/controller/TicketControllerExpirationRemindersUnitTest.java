package com.korur.oba.apps.kazan.ticket.controller;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.MethodParameter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.lang.reflect.Method;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketExpirationPlannedReminderResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketExpirationRecipientResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketExpirationReminderResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketExpirationRemindersResponse;
import com.korur.oba.apps.kazan.ticket.service.TicketExpirationQueryService;
import com.korur.oba.apps.kazan.ticket.service.TicketQueryService;
import com.korur.oba.apps.kazan.ticket.service.TicketService;
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.dojo.exception.handler.mvc_layer.GlobalExceptionHandler;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.annotation.GetUser;
import com.korur.oba.dojo.security.annotation.RequiredUserAccess;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * Pins the reminders read of an expiration ticket as the API serves it: the answer's shape, the refusal of another
 * ticket type, a board out of reach, and the guest role it is open to. The request runs through a standalone
 * MockMvc with the real exception handler.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Reading the expiry reminders of a ticket over HTTP")
class TicketControllerExpirationRemindersUnitTest {

    private final UUID organizationId = UUID.randomUUID();
    private final UUID boardId = UUID.randomUUID();
    private final UUID ticketId = UUID.randomUUID();

    @Mock
    private TicketService ticketService;

    @Mock
    private TicketQueryService ticketQueryService;

    @Mock
    private TicketExpirationQueryService ticketExpirationQueryService;

    private User user;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        user = User.builder().build();
        user.setId(UUID.randomUUID());
        LoggingService loggingService = new LoggingService();
        TicketController controller = new TicketController(ticketService, ticketQueryService,
                ticketExpirationQueryService, loggingService);
        HandlerMethodArgumentResolver userResolver = new HandlerMethodArgumentResolver() {
            @Override
            public boolean supportsParameter(MethodParameter parameter) {
                return parameter.hasParameterAnnotation(GetUser.class);
            }

            @Override
            public Object resolveArgument(MethodParameter parameter, ModelAndViewContainer container,
                                          NativeWebRequest request, WebDataBinderFactory binderFactory) {
                return user;
            }
        };
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setCustomArgumentResolvers(userResolver)
                .setControllerAdvice(new GlobalExceptionHandler(loggingService))
                .build();
    }

    private String path() {
        return "/kazan/boards/" + boardId + "/tickets/" + ticketId + "/expiration-reminders";
    }

    @Nested
    @DisplayName("Reading who was and will be reminded of an expiry")
    class GetExpirationReminders {

        @Test
        @DisplayName("The reminders answer 200 with the sent reminders and the planned steps, without email addresses")
        void expirationTicket_answersSentAndPlanned() throws Exception {
            // Arrange: the expiration ticket has one reminder sent to Ayse and the 7-day step still planned for her.
            UUID recipientId = UUID.randomUUID();
            TicketExpirationRemindersResponse reminders = new TicketExpirationRemindersResponse(
                    List.of(new TicketExpirationReminderResponse(recipientId, "Ayse", "Yilmaz", 30,
                            Instant.parse("2027-01-09T21:59:59Z"), Instant.parse("2026-12-20T07:00:02Z"))),
                    List.of(new TicketExpirationPlannedReminderResponse(7, Instant.parse("2027-01-02T21:59:59Z"),
                            List.of(new TicketExpirationRecipientResponse(recipientId, "Ayse", "Yilmaz")))));
            when(ticketExpirationQueryService.getReminders(user, organizationId, boardId, ticketId))
                    .thenReturn(reminders);

            // Act and Assert: the answer carries both lists with names and steps, and no email address.
            mockMvc.perform(get(path()).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.data.sent[0].recipientId").value(recipientId.toString()))
                    .andExpect(jsonPath("$.data.sent[0].recipientFirstName").value("Ayse"))
                    .andExpect(jsonPath("$.data.sent[0].recipientLastName").value("Yilmaz"))
                    .andExpect(jsonPath("$.data.sent[0].leadDays").value(30))
                    .andExpect(jsonPath("$.data.sent[0].email").doesNotExist())
                    .andExpect(jsonPath("$.data.planned[0].leadDays").value(7))
                    .andExpect(jsonPath("$.data.planned[0].recipients[0].firstName").value("Ayse"))
                    .andExpect(jsonPath("$.data.planned[0].recipients[0].email").doesNotExist());
            verify(ticketExpirationQueryService).getReminders(user, organizationId, boardId, ticketId);
        }

        @Test
        @DisplayName("Another ticket type answers 422 KAZ_VAL_119")
        void otherType_answers422() throws Exception {
            // Arrange: the ticket is not an expiration ticket, so the read refuses it.
            when(ticketExpirationQueryService.getReminders(user, organizationId, boardId, ticketId))
                    .thenThrow(new ValidationException(ExceptionDomainKazanError.VAL_TICKET_NOT_EXPIRATION));

            // Act and Assert: the refusal answers 422 with its own code.
            mockMvc.perform(get(path()).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("KAZ_VAL_119"));
        }

        @Test
        @DisplayName("A board the caller does not reach answers 404, as a missing board does")
        void otherBoard_answers404() throws Exception {
            // Arrange: the caller does not reach the board, so the read answers as for a missing board.
            when(ticketExpirationQueryService.getReminders(user, organizationId, boardId, ticketId))
                    .thenThrow(new NotFoundException(ExceptionDomainKazanError.NOT_BOARD_FOUND));

            // Act and Assert: the answer is 404 with the missing-board code.
            mockMvc.perform(get(path()).header(CommonConstant.HEADER_ORGANIZATION_ID, organizationId))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("KAZ_NOT_001"));
        }

        @Test
        @DisplayName("The reminders are open to a guest of the organization, as the ticket detail is")
        void handler_requiresGuestAccess() throws Exception {
            // Act: the reminders handler is looked up on the controller.
            Method handler = TicketController.class.getMethod("getExpirationReminders", User.class, UUID.class,
                    UUID.class, UUID.class);

            // Assert: it requires no more than the GUEST role.
            RequiredUserAccess access = handler.getAnnotation(RequiredUserAccess.class);
            assertThat(access).isNotNull();
            assertThat(access.value()).isEqualTo(OrganizationMemberRole.GUEST);
        }
    }
}
