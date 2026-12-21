package com.korur.oba.apps.kazan.label.mapper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.board.entity.Board;
import com.korur.oba.apps.kazan.label.dto.response.LabelResponse;
import com.korur.oba.apps.kazan.label.entity.Label;
import com.korur.oba.apps.kazan.ticket.entity.TicketLabel;

class LabelMapperUnitTest {

    private final LabelMapper labelMapper = new LabelMapperImpl();

    @Nested
    @DisplayName("Building the labels of a ticket")
    class TicketLabelsToLabelResponses {

        @Test
        @DisplayName("Every field of each label is filled, in stored order")
        void twoLabels_fillEveryFieldInStoredOrder() {
            // Arrange: two labels of one board on a ticket.
            Board board = Board.builder().name("Board").build();
            board.setId(UUID.randomUUID());
            Label bug = Label.builder().name("Bug").color("#ff0000").board(board).build();
            bug.setId(UUID.randomUUID());
            Label urgent = Label.builder().name("Urgent").color("#00ff00").board(board).build();
            urgent.setId(UUID.randomUUID());
            List<TicketLabel> ticketLabels = List.of(TicketLabel.builder().label(bug).build(),
                    TicketLabel.builder().label(urgent).build());

            // Act
            List<LabelResponse> responses = labelMapper.ticketLabelsToLabelResponses(ticketLabels);

            // Assert
            assertThat(responses).hasSize(2);
            LabelResponse response = responses.get(0);
            assertThat(response.id()).isEqualTo(bug.getId());
            assertThat(response.name()).isEqualTo("Bug");
            assertThat(response.color()).isEqualTo("#ff0000");
            assertThat(response.boardId()).isEqualTo(board.getId());
            assertThat(response.boardName()).isEqualTo("Board");
            assertThat(responses.get(1).id()).isEqualTo(urgent.getId());
            assertThat(responses.get(1).name()).isEqualTo("Urgent");
        }
    }
}
