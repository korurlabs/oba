package com.korur.oba.apps.kazan.agentrun.validator;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 2. Third-party
import org.hibernate.exception.ConstraintViolationException;

// 3. Java SDK
import java.sql.SQLException;
import java.time.Duration;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.agentrun.constant.AgentRunConstant;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.TooManyRequestsException;
import com.korur.oba.dojo.logging.service.LoggingService;

@ExtendWith(MockitoExtension.class)
class AgentRunValidatorUnitTest {

    @Mock
    private LoggingService loggingService;

    private AgentRunValidator validator;

    private final UUID ticketId = UUID.randomUUID();
    private final UUID agentId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        validator = new AgentRunValidator(loggingService);
    }

    @Test
    void ensureNoParallelRun_openRunIndexDeepInTheCauses_throws409() {
        DataIntegrityViolationException violation = new DataIntegrityViolationException("outer",
                new RuntimeException("wrapped", new ConstraintViolationException("duplicate",
                        new SQLException("duplicate"), AgentRunConstant.OPEN_RUN_UNIQUE_CONSTRAINT.toUpperCase())));

        assertThatThrownBy(() -> validator.ensureNoParallelRun(violation, ticketId, agentId))
                .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                        assertThat(exception.getErrorCode()).isEqualTo("KAZ_STA_021"));
    }

    @Test
    void ensureNoParallelRun_otherConstraint_returnsSoTheCallerRethrows() {
        DataIntegrityViolationException violation = new DataIntegrityViolationException("outer",
                new ConstraintViolationException("fk", new SQLException("fk"), "ticket_agent_runs_ticket_id_fk"));

        assertThatCode(() -> validator.ensureNoParallelRun(violation, ticketId, agentId)).doesNotThrowAnyException();
    }

    @Test
    void ensureNoParallelRun_noConstraintInTheCauses_returnsSoTheCallerRethrows() {
        DataIntegrityViolationException violation = new DataIntegrityViolationException("not null",
                new SQLException("null value"));

        assertThatCode(() -> validator.ensureNoParallelRun(violation, ticketId, agentId)).doesNotThrowAnyException();
    }

    @Test
    void ensurePlanRunCapNotReached_belowTheCap_passes() {
        assertThatCode(() -> validator.ensurePlanRunCapNotReached(2, 3, Duration.ofHours(1), ticketId, agentId))
                .doesNotThrowAnyException();
    }

    @Test
    void ensurePlanRunCapNotReached_atTheCap_throws429WithTheWait() {
        assertThatThrownBy(() -> validator.ensurePlanRunCapNotReached(3, 3, Duration.ofMinutes(90), ticketId,
                agentId))
                .isInstanceOfSatisfying(TooManyRequestsException.class, (TooManyRequestsException exception) ->
                        assertThat(exception.getRetryAfter())
                                .isEqualTo(Duration.ofMinutes(90)));
    }
}
