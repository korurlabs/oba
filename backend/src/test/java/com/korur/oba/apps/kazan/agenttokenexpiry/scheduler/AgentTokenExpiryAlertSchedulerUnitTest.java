package com.korur.oba.apps.kazan.agenttokenexpiry.scheduler;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.support.CronExpression;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 2. Third-party

// 3. Java SDK
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.agenttokenexpiry.constant.AgentTokenExpiryAlertConstant;
import com.korur.oba.apps.kazan.agenttokenexpiry.constant.scheduler.AgentTokenExpiryAlertSchedulerLogConstant;
import com.korur.oba.apps.kazan.agenttokenexpiry.mock_data.AgentTokenExpiryAlertMocks;
import com.korur.oba.apps.kazan.agenttokenexpiry.service.AgentTokenExpiryAlertService;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.token.entity.ApiToken;
import com.korur.oba.dojo.security.token.service.ApiTokenQueryService;
import com.korur.oba.dojo.time.BusinessCalendar;
import com.korur.oba.shrine.identity.entity.User;

@ExtendWith(MockitoExtension.class)
class AgentTokenExpiryAlertSchedulerUnitTest {

    private static final Instant NOW = Instant.parse("2026-11-30T07:00:00Z");
    private static final Instant THIRTY_DAYS_ON = Instant.parse("2026-12-30T07:00:00Z");

    @Mock
    private AgentTokenExpiryAlertService agentTokenExpiryAlertService;
    @Mock
    private ApiTokenQueryService apiTokenQueryService;
    @Mock
    private LoggingService loggingService;

    private User agent;
    private AgentTokenExpiryAlertScheduler scheduler;

    @BeforeEach
    void setUp() {
        agent = AgentTokenExpiryAlertMocks.agent("Triage bot", UUID.randomUUID(), UUID.randomUUID());
        scheduler = new AgentTokenExpiryAlertScheduler(agentTokenExpiryAlertService, apiTokenQueryService,
                Clock.fixed(NOW, ZoneOffset.UTC), loggingService);
    }

    @Test
    void alertEndingTokens_fixedClock_readsTheTokensEndingAfterNowAndAtMostThirtyDaysOn() {
        // Arrange
        when(apiTokenQueryService.findLiveOfAgentsEndingBetween(NOW, THIRTY_DAYS_ON)).thenReturn(List.of());

        // Act
        scheduler.alertEndingTokens();

        // Assert
        assertThat(AgentTokenExpiryAlertConstant.ALERT_LEAD).isEqualTo(Duration.ofDays(30));
        verify(apiTokenQueryService).findLiveOfAgentsEndingBetween(NOW, THIRTY_DAYS_ON);
        verifyNoInteractions(agentTokenExpiryAlertService);
    }

    @Test
    void alertEndingTokens_agentTokenAndCloudKeyEndingSoon_raisesAnAlertForEach() {
        // Arrange
        ApiToken token = AgentTokenExpiryAlertMocks.agentToken(agent, THIRTY_DAYS_ON);
        ApiToken cloudKey = AgentTokenExpiryAlertMocks.cloudKey(agent, NOW.plus(Duration.ofDays(3)));
        when(apiTokenQueryService.findLiveOfAgentsEndingBetween(NOW, THIRTY_DAYS_ON))
                .thenReturn(List.of(cloudKey, token));
        when(agentTokenExpiryAlertService.raiseAlert(cloudKey)).thenReturn(true);
        when(agentTokenExpiryAlertService.raiseAlert(token)).thenReturn(false);

        // Act
        scheduler.alertEndingTokens();

        // Assert
        verify(agentTokenExpiryAlertService).raiseAlert(cloudKey);
        verify(agentTokenExpiryAlertService).raiseAlert(token);
        verify(loggingService).info(any(), eq(LogLayer.SCHEDULER),
                eq(AgentTokenExpiryAlertSchedulerLogConstant.RUN_COMPLETED), eq(2), eq(THIRTY_DAYS_ON), eq(1), eq(0));
    }

    @Test
    void alertEndingTokens_oneAlertFails_logsTheErrorAndStillAlertsTheOthers() {
        // Arrange
        ApiToken failing = AgentTokenExpiryAlertMocks.agentToken(agent, NOW.plus(Duration.ofDays(5)));
        ApiToken other = AgentTokenExpiryAlertMocks.cloudKey(agent, NOW.plus(Duration.ofDays(6)));
        NotFoundException failure = new NotFoundException(ExceptionDomainKazanError.NOT_BOARD_FOUND);
        when(apiTokenQueryService.findLiveOfAgentsEndingBetween(NOW, THIRTY_DAYS_ON))
                .thenReturn(List.of(failing, other));
        when(agentTokenExpiryAlertService.raiseAlert(failing)).thenThrow(failure);
        when(agentTokenExpiryAlertService.raiseAlert(other)).thenReturn(true);

        // Act
        scheduler.alertEndingTokens();

        // Assert
        verify(loggingService).error(any(), eq(LogLayer.SCHEDULER),
                eq(AgentTokenExpiryAlertSchedulerLogConstant.TOKEN_FAILED), eq(failure), eq(failing.getId()),
                eq(failing.getOrganizationId()));
        verify(agentTokenExpiryAlertService).raiseAlert(other);
        verify(loggingService).info(any(), eq(LogLayer.SCHEDULER),
                eq(AgentTokenExpiryAlertSchedulerLogConstant.RUN_COMPLETED), eq(2), eq(THIRTY_DAYS_ON), eq(1), eq(1));
    }

    @Test
    void alertEndingTokens_alertFailedOnOneDay_isRaisedAgainOnTheNextDailyRun() {
        // Arrange
        ApiToken token = AgentTokenExpiryAlertMocks.agentToken(agent, NOW.plus(Duration.ofDays(29)));
        NotFoundException failure = new NotFoundException(ExceptionDomainKazanError.NOT_BOARD_FOUND);
        when(apiTokenQueryService.findLiveOfAgentsEndingBetween(NOW, THIRTY_DAYS_ON)).thenReturn(List.of(token));
        when(agentTokenExpiryAlertService.raiseAlert(token)).thenThrow(failure).thenReturn(true);

        // Act
        scheduler.alertEndingTokens();
        scheduler.alertEndingTokens();

        // Assert
        verify(agentTokenExpiryAlertService, times(2)).raiseAlert(token);
        verify(loggingService, times(1)).error(any(), eq(LogLayer.SCHEDULER),
                eq(AgentTokenExpiryAlertSchedulerLogConstant.TOKEN_FAILED), eq(failure), eq(token.getId()),
                eq(token.getOrganizationId()));
    }

    @Test
    void alertEndingTokens_tokensCannotBeRead_logsTheErrorAndRaisesNothing() {
        // Arrange
        QueryTimeoutException failure = new QueryTimeoutException("statement timeout");
        when(apiTokenQueryService.findLiveOfAgentsEndingBetween(NOW, THIRTY_DAYS_ON)).thenThrow(failure);

        // Act
        scheduler.alertEndingTokens();

        // Assert
        verify(loggingService).error(any(), eq(LogLayer.SCHEDULER),
                eq(AgentTokenExpiryAlertSchedulerLogConstant.TOKENS_NOT_READ), eq(failure), eq(THIRTY_DAYS_ON));
        verifyNoInteractions(agentTokenExpiryAlertService);
        verify(loggingService, times(0)).info(any(), eq(LogLayer.SCHEDULER),
                eq(AgentTokenExpiryAlertSchedulerLogConstant.RUN_COMPLETED), anyInt(), any(), anyInt(), anyInt());
    }

    @Test
    void alertEndingTokens_schedule_runsOnceADayInUtc() throws NoSuchMethodException {
        // Arrange
        Scheduled scheduled = AgentTokenExpiryAlertScheduler.class.getMethod("alertEndingTokens")
                .getAnnotation(Scheduled.class);
        CronExpression cron = CronExpression.parse(scheduled.cron());
        ZonedDateTime start = ZonedDateTime.parse("2026-11-30T07:00:00Z");

        // Act
        ZonedDateTime first = cron.next(start);
        ZonedDateTime second = cron.next(first);

        // Assert
        assertThat(scheduled.zone()).isEqualTo(BusinessCalendar.SCHEDULER_ZONE_ID).isEqualTo("UTC");
        assertThat(first).isEqualTo(ZonedDateTime.parse("2026-12-01T07:00:00Z"));
        assertThat(Duration.between(first, second)).isEqualTo(Duration.ofDays(1));
    }
}
