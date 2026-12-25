package com.korur.oba.apps.mail.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.io.IOException;

// 4. Internal
import com.korur.oba.apps.mail.dto.response.MailboxCountsResponse;
import com.korur.oba.apps.mail.mapper.MailboxMapper;
import com.korur.oba.apps.mail.mock_data.MailTestBench;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Reading the user's mail")
class MailboxQueryServiceImplUnitTest {

    private MailTestBench bench;
    private MailboxQueryServiceImpl service;

    @BeforeEach
    void setUp() throws IOException {
        bench = new MailTestBench();
        service = new MailboxQueryServiceImpl(bench.accessHelper, new MailboxMapper(), bench.mailClient,
                bench.loggingService);
    }

    @AfterEach
    void tearDown() {
        bench.close();
    }

    @Nested
    @DisplayName("Counting mail")
    class CountMail {

        @Test
        @DisplayName("The inbox counts unread mail, the others all mail, and a folder that is not there counts 0")
        void mailboxWithoutLater_countsTheOthers() {
            // Act: count the mail of a mailbox that has no folder for later yet.
            MailboxCountsResponse counts = service.countMail();

            // Assert: the unread mail of the inbox and all mail of the rest.
            assertThat(counts).isEqualTo(new MailboxCountsResponse(4, 0, 2, 3));
        }
    }
}
