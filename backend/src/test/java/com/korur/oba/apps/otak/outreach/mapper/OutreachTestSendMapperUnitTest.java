package com.korur.oba.apps.otak.outreach.mapper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.otak.mailsender.entity.MailSender;
import com.korur.oba.apps.otak.outreach.dto.internal.ComposedOutreachMailInternal;
import com.korur.oba.apps.otak.outreach.dto.response.OutreachTestSendResponse;
import com.korur.oba.connect.notification.dto.Mail;
import com.korur.oba.apps.otak.outreach.entity.Outreach;
import com.korur.oba.apps.otak.outreach.entity.OutreachTestSend;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.storage.dto.response.attachment.AttachmentResponse;
import com.korur.oba.shrine.storage.enums.common.StorageEntityType;

class OutreachTestSendMapperUnitTest {

    private OutreachTestSendMapper mapper;

    @BeforeEach
    void setUp() {
        mapper = new OutreachTestSendMapper(new LoggingService());
    }

    private OutreachTestSend testSend(String subject, Instant sentAt) {
        OutreachTestSend testSend = OutreachTestSend.builder()
                .outreachId(UUID.randomUUID())
                .mailSenderId(UUID.randomUUID())
                .mailSenderAddress("sales@korur.example")
                .sentTo("merthan@korur.example")
                .sentAt(sentAt)
                .subject(subject)
                .body("Beste Jan,\nTot snel.")
                .attachmentNames(List.of("Offerte.pdf", "Voorwaarden.pdf"))
                .build();
        testSend.setId(UUID.randomUUID());
        return testSend;
    }

    @Nested
    @DisplayName("Recording a test that went out")
    class ToEntity {

        @Test
        @DisplayName("The record keeps the subject, plain body, attachment names and the sender as it was")
        void sentTest_fillsEveryField() {
            // Arrange
            UUID outreachId = UUID.randomUUID();
            MailSender mailSender = MailSender.builder().mailAddress("sales@korur.example").build();
            mailSender.setId(UUID.randomUUID());
            Instant sentAt = Instant.parse("2026-12-19T10:15:00Z");
            Mail message = new Mail("sales@korur.example", List.of("merthan@korur.example"), "Versie 3",
                    "<p>Beste Jan,</p>", List.of());
            ComposedOutreachMailInternal composed = new ComposedOutreachMailInternal(message,
                    List.of("Offerte.pdf"), "Beste Jan,");

            // Act
            OutreachTestSend testSend = mapper.toEntity(outreachId, mailSender, "merthan@korur.example", sentAt,
                    composed);

            // Assert
            assertThat(testSend.getOutreachId()).isEqualTo(outreachId);
            assertThat(testSend.getMailSenderId()).isEqualTo(mailSender.getId());
            assertThat(testSend.getMailSenderAddress()).isEqualTo("sales@korur.example");
            assertThat(testSend.getSentTo()).isEqualTo("merthan@korur.example");
            assertThat(testSend.getSentAt()).isEqualTo(sentAt);
            assertThat(testSend.getSubject()).isEqualTo("Versie 3");
            assertThat(testSend.getBody()).isEqualTo("Beste Jan,");
            assertThat(testSend.getAttachmentNames()).containsExactly("Offerte.pdf");
        }
    }

    @Nested
    @DisplayName("Keeping a sent rehearsal outreach as a test send")
    class ToConvertedEntity {

        @Test
        @DisplayName("The record keeps the rehearsal's mail, recipient, send time and sender under the target")
        void sentRehearsal_fillsEveryField() {
            // Arrange
            UUID targetOutreachId = UUID.randomUUID();
            Instant sentAt = Instant.parse("2026-12-01T08:30:00Z");
            Outreach source = Outreach.builder().id(UUID.randomUUID()).mailSenderId(UUID.randomUUID())
                    .sentTo("merthan@korur.example").sentAt(sentAt).build();
            com.korur.oba.apps.otak.mail.entity.Mail mail = com.korur.oba.apps.otak.mail.entity.Mail.builder()
                    .subject("Versie 3").body("Beste Jan,").build();
            List<AttachmentResponse> attachments = List.of(attachment("Offerte.pdf"), attachment("Voorwaarden.pdf"));

            // Act
            OutreachTestSend testSend = mapper.toConvertedEntity(targetOutreachId, source, mail,
                    "sales@korur.example", attachments);

            // Assert
            assertThat(testSend.getOutreachId()).isEqualTo(targetOutreachId);
            assertThat(testSend.getMailSenderId()).isEqualTo(source.getMailSenderId());
            assertThat(testSend.getMailSenderAddress()).isEqualTo("sales@korur.example");
            assertThat(testSend.getSentTo()).isEqualTo("merthan@korur.example");
            assertThat(testSend.getSentAt()).isEqualTo(sentAt);
            assertThat(testSend.getSubject()).isEqualTo("Versie 3");
            assertThat(testSend.getBody()).isEqualTo("Beste Jan,");
            assertThat(testSend.getAttachmentNames()).containsExactly("Offerte.pdf", "Voorwaarden.pdf");
        }

        private AttachmentResponse attachment(String fileName) {
            return new AttachmentResponse(UUID.randomUUID(), "url", fileName, "application/pdf", 10L,
                    StorageEntityType.MAIL, UUID.randomUUID(), Instant.parse("2026-12-01T08:00:00Z"), null, null,
                    null);
        }
    }

    @Nested
    @DisplayName("Mapping one test send")
    class ToResponse {

        @Test
        @DisplayName("Every field of the snapshot reaches the response")
        void storedTestSend_fillsEveryField() {
            // Arrange
            OutreachTestSend testSend = testSend("Versie 3", Instant.parse("2026-12-19T10:15:00Z"));

            // Act
            OutreachTestSendResponse response = mapper.toResponse(testSend);

            // Assert
            assertThat(response.id()).isEqualTo(testSend.getId());
            assertThat(response.outreachId()).isEqualTo(testSend.getOutreachId());
            assertThat(response.sentTo()).isEqualTo("merthan@korur.example");
            assertThat(response.sentAt()).isEqualTo(Instant.parse("2026-12-19T10:15:00Z"));
            assertThat(response.mailSenderId()).isEqualTo(testSend.getMailSenderId());
            assertThat(response.mailSenderAddress()).isEqualTo("sales@korur.example");
            assertThat(response.subject()).isEqualTo("Versie 3");
            assertThat(response.body()).isEqualTo("Beste Jan,\nTot snel.");
            assertThat(response.attachmentNames()).containsExactly("Offerte.pdf", "Voorwaarden.pdf");
        }

        @Test
        @DisplayName("A test whose sender was deleted shows no sender id but keeps the address")
        void senderDeleted_keepsTheAddressWithoutAnId() {
            // Arrange
            OutreachTestSend testSend = testSend("Versie 1", Instant.parse("2026-12-18T09:00:00Z"));
            testSend.setMailSenderId(null);

            // Act
            OutreachTestSendResponse response = mapper.toResponse(testSend);

            // Assert
            assertThat(response.mailSenderId()).isNull();
            assertThat(response.mailSenderAddress()).isEqualTo("sales@korur.example");
        }
    }

    @Nested
    @DisplayName("Mapping the test sends of an outreach")
    class ToListResponses {

        @Test
        @DisplayName("The responses keep the newest-first order of the stored list")
        void severalTestSends_keepTheirOrder() {
            // Arrange
            OutreachTestSend newest = testSend("Versie 3", Instant.parse("2026-12-19T10:15:00Z"));
            OutreachTestSend oldest = testSend("Versie 1", Instant.parse("2026-12-18T09:00:00Z"));

            // Act
            List<OutreachTestSendResponse> responses = mapper.toListResponses(List.of(newest, oldest));

            // Assert
            assertThat(responses).hasSize(2);
            assertThat(responses.get(0).id()).isEqualTo(newest.getId());
            assertThat(responses.get(0).subject()).isEqualTo("Versie 3");
            assertThat(responses.get(1).id()).isEqualTo(oldest.getId());
            assertThat(responses.get(1).subject()).isEqualTo("Versie 1");
        }

        @Test
        @DisplayName("An outreach without tests maps to an empty list")
        void noTestSends_returnsAnEmptyList() {
            // Act
            List<OutreachTestSendResponse> responses = mapper.toListResponses(List.of());

            // Assert
            assertThat(responses).isEmpty();
        }
    }
}
