package com.korur.oba.connect.nvd.helper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 3. Java SDK
import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// 4. Internal
import com.korur.oba.connect.nvd.NvdFixtures;
import com.korur.oba.connect.nvd.dto.NvdAffectedVersion;
import com.korur.oba.connect.nvd.dto.NvdCveEntry;
import com.korur.oba.connect.nvd.dto.NvdCvePage;
import com.korur.oba.connect.nvd.dto.api.NvdCveApiResponse;
import com.korur.oba.connect.nvd.enums.NvdCvssSeverity;
import com.korur.oba.connect.nvd.exception.ExceptionDomainNvdError;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;

/**
 * Pins how an NVD answer becomes the CVEs of one application: which score and description are kept,
 * which criteria become affected versions, and that a malformed CVE is left out and named instead of
 * guessed or failing the page.
 */
@DisplayName("Reading NVD's CVEs")
class NvdCveParserUnitTest {

    private static final String CHROME_PREFIX = "cpe:2.3:a:google:chrome:";

    private static Map<String, NvdCveEntry> readChromePage() {
        NvdCvePage page = NvdCveParser.readPage(NvdFixtures.readResponse(NvdFixtures.CVES_PAGE), "google", "chrome");
        Map<String, NvdCveEntry> cves = new HashMap<>();
        for (NvdCveEntry cve : page.cves()) {
            cves.put(cve.cveId(), cve);
        }
        return cves;
    }

    private static NvdCveApiResponse.Cve aCve(String description) {
        return new NvdCveApiResponse.Cve("CVE-2026-30000", "2026-11-07T10:00:00.000", "2026-11-08T10:00:00.000",
                "Analyzed", List.of(new NvdCveApiResponse.Description("en", description)), null, null);
    }

    @Nested
    @DisplayName("Reading a page")
    class ReadPage {

        @Test
        @DisplayName("The well-formed CVEs are read and the malformed ones named as skipped")
        void recordedPage_readsWellFormedAndNamesSkipped() {
            // Arrange: the recorded page holds five well-formed and four malformed CVEs.
            NvdCveApiResponse response = NvdFixtures.readResponse(NvdFixtures.CVES_PAGE);

            // Act: read it for Chrome.
            NvdCvePage page = NvdCveParser.readPage(response, "google", "chrome");

            // Assert: NVD's total is kept, and the malformed ones are left out by id.
            assertThat(page.totalResults()).isEqualTo(1208);
            assertThat(page.resultCount()).isEqualTo(8);
            assertThat(page.cves()).extracting(NvdCveEntry::cveId)
                    .containsExactly("CVE-2026-17720", "CVE-2026-20001", "CVE-2026-20002", "CVE-2026-20003");
            assertThat(page.skippedCveIds())
                    .containsExactly("CVE-2026-20004", "CVE-26-1", "CVE-2026-20005", "CVE-2026-20006");
        }

        @Test
        @DisplayName("NVD's UTC times without an offset are read as UTC")
        void times_areReadAsUtc() {
            // Act: read the recorded page.
            NvdCveEntry cve = readChromePage().get("CVE-2026-17720");

            // Assert: the times are the same instants in UTC.
            assertThat(cve.publishedAt()).isEqualTo(Instant.parse("2026-07-30T01:16:34.587Z"));
            assertThat(cve.lastModifiedAt()).isEqualTo(Instant.parse("2026-10-24T13:10:00.147Z"));
        }

        @Test
        @DisplayName("CVSS 3.1 comes first, NVD's own score is preferred, and 4.0 is used before 3.0")
        void cvss_isChosenByVersionThenSource() {
            // Act: read the recorded page.
            Map<String, NvdCveEntry> cves = readChromePage();

            // Assert: a lone 3.1 score of another source is kept, 4.0 wins over 3.0, and NVD's 3.1 wins over the CNA's.
            assertThat(cves.get("CVE-2026-17720").cvss().version()).isEqualTo("3.1");
            assertThat(cves.get("CVE-2026-17720").cvss().severity()).isEqualTo(NvdCvssSeverity.LOW);
            assertThat(cves.get("CVE-2026-20001").cvss().version()).isEqualTo("4.0");
            assertThat(cves.get("CVE-2026-20001").cvss().baseScore()).isEqualByComparingTo("9.3");
            assertThat(cves.get("CVE-2026-20002").cvss().baseScore()).isEqualByComparingTo("7.5");
            assertThat(cves.get("CVE-2026-20002").cvss().severity()).isEqualTo(NvdCvssSeverity.HIGH);
        }

        @Test
        @DisplayName("The English description is kept, and a CVE without one has none")
        void englishDescription_isKept() {
            // Act: read the recorded page.
            Map<String, NvdCveEntry> cves = readChromePage();

            // Assert: the Spanish text is ignored.
            assertThat(cves.get("CVE-2026-17720").description()).startsWith("Insufficient policy enforcement");
            assertThat(cves.get("CVE-2026-20002").description()).isNull();
        }

        @Test
        @DisplayName("Only the application's own vulnerable criteria become affected versions, each once")
        void affectedVersions_areTheApplicationsOwn() {
            // Act: read the recorded page.
            Map<String, NvdCveEntry> cves = readChromePage();

            // Assert: a repeated range is kept once; Edge, Chrome OS and macOS are not Chrome; "-" names no version.
            assertThat(cves.get("CVE-2026-17720").affectedVersions())
                    .containsExactly(new NvdAffectedVersion(null, null, null, null, "151.0.7922.72"));
            assertThat(cves.get("CVE-2026-20001").affectedVersions())
                    .containsExactly(new NvdAffectedVersion("150.0.7871.12", null, null, null, null));
            assertThat(cves.get("CVE-2026-20002").affectedVersions())
                    .containsExactly(new NvdAffectedVersion(null, "149.0", null, "150.0.7871.99", null));
        }

        @Test
        @DisplayName("A rejected CVE is read with its status and no score or versions")
        void rejectedCve_isReadWithoutVersions() {
            // Act: read the recorded page.
            NvdCveEntry cve = readChromePage().get("CVE-2026-20003");

            // Assert: the status says rejected, and nothing can match it.
            assertThat(cve.vulnStatus()).isEqualTo("Rejected");
            assertThat(cve.cvss()).isNull();
            assertThat(cve.affectedVersions()).isEmpty();
        }

        @Test
        @DisplayName("An answer without a total is unreadable")
        void answerWithoutTotal_isUnreadable() {
            // Arrange: an answer that is JSON but not NVD's.
            NvdCveApiResponse response = new NvdCveApiResponse(null, List.of());

            // Act and Assert: it is refused as unreadable.
            assertThatThrownBy(() -> NvdCveParser.readPage(response, "google", "chrome"))
                    .isInstanceOf(ApplicationException.class)
                    .extracting(exception -> ((ApplicationException) exception).getErrorCode())
                    .isEqualTo(ExceptionDomainNvdError.UPS_NVD_ANSWER_UNREADABLE.getCode());
        }
    }

    @Nested
    @DisplayName("Reading one CVE")
    class ReadCve {

        @Test
        @DisplayName("A description longer than the column is cut to 2000 characters")
        void longDescription_isCut() {
            // Arrange: a description of 2500 characters.
            NvdCveApiResponse.Cve cve = aCve("a".repeat(2500));

            // Act: read it.
            NvdCveEntry entry = NvdCveParser.readCve(cve, CHROME_PREFIX);

            // Assert: it is cut to the stored length.
            assertThat(entry.description()).hasSize(2000);
        }

        @Test
        @DisplayName("A cut never splits a character outside the basic plane")
        void cut_keepsSurrogatePairsWhole() {
            // Arrange: a pair of chars that would be split at the 2000th character.
            NvdCveApiResponse.Cve cve = aCve("a".repeat(1999) + "\uD83D\uDD12" + "b".repeat(10));

            // Act: read it.
            NvdCveEntry entry = NvdCveParser.readCve(cve, CHROME_PREFIX);

            // Assert: the pair is dropped whole.
            assertThat(entry.description()).isEqualTo("a".repeat(1999));
        }

        @Test
        @DisplayName("A NUL character, which PostgreSQL text cannot hold, is removed from the description")
        void nulCharacter_isRemoved() {
            // Arrange: a description with a NUL character inside.
            NvdCveApiResponse.Cve cve = aCve("Heap\0 overflow");

            // Act: read it.
            NvdCveEntry entry = NvdCveParser.readCve(cve, CHROME_PREFIX);

            // Assert: the character is gone.
            assertThat(entry.description()).isEqualTo("Heap overflow");
        }

        @Test
        @DisplayName("A status that is not a word NVD uses is refused as malformed")
        void unknownStatusShape_isMalformed() {
            // Arrange: a status with markup in it.
            NvdCveApiResponse.Cve cve = new NvdCveApiResponse.Cve("CVE-2026-30000", "2026-11-07T10:00:00.000",
                    "2026-11-08T10:00:00.000", "<b>Analyzed</b>", null, null, null);

            // Act and Assert: it is refused.
            assertThatThrownBy(() -> NvdCveParser.readCve(cve, CHROME_PREFIX))
                    .isInstanceOf(ApplicationException.class)
                    .extracting(exception -> ((ApplicationException) exception).getErrorCode())
                    .isEqualTo(ExceptionDomainNvdError.UPS_NVD_CVE_MALFORMED.getCode());
        }

        @Test
        @DisplayName("An exact version with a range bound is refused as malformed")
        void exactVersionWithBound_isMalformed() {
            // Arrange: a criteria with a version that also carries an end bound.
            NvdCveApiResponse.CpeMatch match = new NvdCveApiResponse.CpeMatch(true,
                    "cpe:2.3:a:google:chrome:150.0:*:*:*:*:*:*:*", null, null, null, "151.0");
            NvdCveApiResponse.Cve cve = new NvdCveApiResponse.Cve("CVE-2026-30000", "2026-11-07T10:00:00.000",
                    "2026-11-08T10:00:00.000", "Analyzed", null, null, List.of(new NvdCveApiResponse.Configuration(
                    List.of(new NvdCveApiResponse.Node(List.of(match))))));

            // Act and Assert: it is refused.
            assertThatThrownBy(() -> NvdCveParser.readCve(cve, CHROME_PREFIX))
                    .isInstanceOf(ApplicationException.class)
                    .extracting(exception -> ((ApplicationException) exception).getErrorCode())
                    .isEqualTo(ExceptionDomainNvdError.UPS_NVD_CVE_MALFORMED.getCode());
        }

        @Test
        @DisplayName("A score above 10 is refused as malformed")
        void scoreAboveTen_isMalformed() {
            // Arrange: a CVSS 3.1 score of 11.
            NvdCveApiResponse.Metrics metrics = new NvdCveApiResponse.Metrics(List.of(new NvdCveApiResponse.Metric(
                    "Primary", new NvdCveApiResponse.CvssData(new BigDecimal("11.0"), "CRITICAL"))), null, null);
            NvdCveApiResponse.Cve cve = new NvdCveApiResponse.Cve("CVE-2026-30000", "2026-11-07T10:00:00.000",
                    "2026-11-08T10:00:00.000", "Analyzed", null, metrics, null);

            // Act and Assert: it is refused.
            assertThatThrownBy(() -> NvdCveParser.readCve(cve, CHROME_PREFIX))
                    .isInstanceOf(ApplicationException.class)
                    .extracting(exception -> ((ApplicationException) exception).getErrorCode())
                    .isEqualTo(ExceptionDomainNvdError.UPS_NVD_CVE_MALFORMED.getCode());
        }
    }
}
