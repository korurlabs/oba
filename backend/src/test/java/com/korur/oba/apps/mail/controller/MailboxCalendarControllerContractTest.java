package com.korur.oba.apps.mail.controller;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

// 3. Java SDK
import java.io.IOException;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.mail.mock_data.MailTestBench;
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.dojo.exception.handler.mvc_layer.GlobalExceptionHandler;

import static com.korur.oba.apps.mail.mock_data.MailTestBench.event;
import static com.korur.oba.apps.mail.mock_data.MailTestBench.listed;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DisplayName("The contract of the calendar")
class MailboxCalendarControllerContractTest {

    private MailTestBench bench;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() throws IOException {
        bench = new MailTestBench();
        bench.stalwart.answerMethod("CalendarEvent/query", "{\"ids\":[\"e1\"]}");
        bench.stalwart.answerMethod("CalendarEvent/get", listed(event("e1", "2026-12-28", "accepted", "")));
        mockMvc = MockMvcBuilders.standaloneSetup(new MailboxCalendarController(bench.calendarService,
                        bench.loggingService))
                .setControllerAdvice(new GlobalExceptionHandler(bench.loggingService))
                .build();
    }

    @AfterEach
    void tearDown() {
        bench.close();
    }

    @Nested
    @DisplayName("GET /mail/calendar/events")
    class ListEvents {

        @Test
        @DisplayName("An event has the names and the lower-case values the web app reads")
        void events_haveTheNamesOfTheWebApp() throws Exception {
            // Act and Assert: every value by its name.
            mockMvc.perform(get("/mail/calendar/events").param("from", "2026-12-27T21:00:00Z")
                            .param("to", "2027-01-03T21:00:00Z").param("timeZone", "Europe/Istanbul")
                            .header(CommonConstant.HEADER_ORGANIZATION_ID, UUID.randomUUID()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[0].startsAt").value("2026-12-28T08:00:00Z"))
                    .andExpect(jsonPath("$.data[0].place").value("private"))
                    .andExpect(jsonPath("$.data[0].invitation.answer").value("accepted"));
        }

        @ParameterizedTest(name = "from {0} to {1}")
        @CsvSource({"next,2027-01-03T21:00:00Z", "2026-12-28,2027-01-03T21:00:00Z", ",2027-01-03T21:00:00Z",
                "2026-12-27T21:00:00Z,"})
        @DisplayName("A period needs two instants")
        void wrongPeriod_answers422(String from, String to) throws Exception {
            // Act and Assert: refused before the mail server is asked.
            mockMvc.perform(get("/mail/calendar/events").param("from", from).param("to", to)
                            .header(CommonConstant.HEADER_ORGANIZATION_ID, UUID.randomUUID()))
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
            assertThat(bench.stalwart.requests()).isEmpty();
        }

        @Test
        @DisplayName("A period longer than a calendar shows says so")
        void longPeriod_answers422() throws Exception {
            // Act and Assert: with a code of its own.
            mockMvc.perform(get("/mail/calendar/events").param("from", "2026-12-01T00:00:00Z")
                            .param("to", "2026-12-31T00:00:00Z")
                            .header(CommonConstant.HEADER_ORGANIZATION_ID, UUID.randomUUID()))
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.error.code").value("MAIL_VAL_012"));
        }
    }
}
