package com.korur.oba.apps.kazan.ticket.helper;

// 1. Framework-level
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.util.Arrays;
import java.util.List;
import java.util.Set;

// 4. Internal
import com.korur.oba.apps.kazan.ticket.enums.TicketStatus;
import com.korur.oba.shrine.agent.enums.AgentTicketStage;

class AgentTicketStageMapperUnitTest {

    // The mapping goes by name, so a status added to one enum and not the other must fail here
    // instead of failing a ticket change at run time.
    @Test
    void enums_haveTheSameNamesInTheSameOrder() {
        List<String> statuses = Arrays.stream(TicketStatus.values()).map(Enum::name).toList();
        List<String> stages = Arrays.stream(AgentTicketStage.values()).map(Enum::name).toList();

        assertThat(stages).isEqualTo(statuses);
    }

    @ParameterizedTest
    @EnumSource(TicketStatus.class)
    void toStage_everyStatus_mapsToTheStageOfTheSameName(TicketStatus status) {
        AgentTicketStage stage = AgentTicketStageMapper.toStage(status);

        assertThat(stage.name()).isEqualTo(status.name());
        assertThat(AgentTicketStageMapper.toStatus(stage)).isEqualTo(status);
    }

    @Test
    void toStatuses_mapsEveryStage() {
        Set<TicketStatus> statuses = AgentTicketStageMapper.toStatuses(
                Set.of(AgentTicketStage.TODO, AgentTicketStage.IN_REVIEW));

        assertThat(statuses).containsExactlyInAnyOrder(TicketStatus.TODO, TicketStatus.IN_REVIEW);
    }

    @Test
    void toStatuses_noStages_returnsAnEmptySet() {
        assertThat(AgentTicketStageMapper.toStatuses(Set.of())).isEmpty();
    }
}
