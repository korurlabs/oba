package com.korur.oba.connect.nvd.repository.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 3. Java SDK
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

// 4. Internal
import com.korur.oba.connect.nvd.dto.NvdAffectedVersion;
import com.korur.oba.connect.nvd.dto.NvdCveEntry;
import com.korur.oba.connect.nvd.dto.NvdCvssScore;
import com.korur.oba.connect.nvd.dto.projection.NvdApplicationCveProjection;
import com.korur.oba.connect.nvd.entity.NvdCpeProduct;
import com.korur.oba.connect.nvd.entity.NvdCve;
import com.korur.oba.connect.nvd.entity.NvdCveAffectedVersion;
import com.korur.oba.connect.nvd.enums.NvdCvssSeverity;
import com.korur.oba.connect.nvd.repository.NvdCpeProductRepository;
import com.korur.oba.connect.nvd.repository.NvdCveAffectedVersionRepository;
import com.korur.oba.connect.nvd.repository.NvdCveRepository;
import com.korur.oba.connect.nvd.service.NvdCveService;
import com.korur.oba.support.ObaIntegrationTest;

/**
 * Runs the NVD CVE tables against the Flyway-migrated PostgreSQL schema. The seeded applications, the
 * constraints that keep a CVE and an affected version once, and the upsert that replaces an
 * application's versions on re-import are database behaviour a mock cannot show. The tables are global,
 * so each test makes CPEs and CVE ids no other test uses.
 */
@DisplayName("Storing NVD CVEs in PostgreSQL")
class NvdCveRepositoryIT extends ObaIntegrationTest {

    @Autowired
    private NvdCpeProductRepository productRepository;

    @Autowired
    private NvdCveRepository cveRepository;

    @Autowired
    private NvdCveAffectedVersionRepository affectedVersionRepository;

    @Autowired
    private NvdCveService cveService;

    private static String aCveId() {
        return "CVE-2099-" + ThreadLocalRandom.current().nextInt(1_000_000, 10_000_000);
    }

    private NvdCpeProduct aProduct(Instant cvesModifiedThrough) {
        String vendor = "vendor" + ThreadLocalRandom.current().nextInt(1_000_000, 10_000_000);
        return productRepository.saveAndFlush(NvdCpeProduct.builder().bundleId("com.example." + vendor)
                .displayName("Example").cpeVendor(vendor).cpeProduct("app")
                .cvesModifiedThrough(cvesModifiedThrough).build());
    }

    private static NvdCve aCve(String cveId) {
        return NvdCve.builder().cveId(cveId).publishedAt(Instant.parse("2026-11-01T10:00:00Z"))
                .lastModifiedAt(Instant.parse("2026-12-01T10:00:00Z")).vulnStatus("Analyzed").build();
    }

    private static NvdAffectedVersion endExcluding(String version) {
        return new NvdAffectedVersion(null, null, null, null, version);
    }

    private static NvdCveEntry anEntry(String cveId, Instant lastModifiedAt, List<NvdAffectedVersion> versions) {
        return new NvdCveEntry(cveId, Instant.parse("2026-11-01T10:00:00Z"), lastModifiedAt, "Analyzed",
                new NvdCvssScore("3.1", new BigDecimal("8.8"), NvdCvssSeverity.HIGH), "Heap overflow", versions);
    }

    private static List<String> endBounds(List<NvdCveAffectedVersion> versions) {
        List<String> ends = new ArrayList<>();
        for (NvdCveAffectedVersion version : versions) {
            ends.add(version.getVersionEndExcluding());
        }
        return ends;
    }

    @Nested
    @DisplayName("The seeded applications")
    class SeededProducts {

        @Test
        @DisplayName("Chrome, Firefox and VS Code are mapped to the CPEs NVD uses")
        void browsersAndDeveloperTools_areSeeded() {
            // Arrange: the migration seeded the applications.

            // Act: read every application.
            List<NvdCpeProduct> products = productRepository.findAllInImportOrder();

            // Assert: the browsers and developer tools are there under their CPEs.
            List<String> cpes = new ArrayList<>();
            for (NvdCpeProduct product : products) {
                cpes.add(product.getBundleId() + "=" + product.getCpeVendor() + ":" + product.getCpeProduct());
            }
            assertThat(cpes).contains("com.google.Chrome=google:chrome", "org.mozilla.firefox=mozilla:firefox",
                    "com.microsoft.VSCode=microsoft:visual_studio_code");
        }
    }

    @Nested
    @DisplayName("Saving rows")
    class SaveAndFlush {

        @Test
        @DisplayName("A CPE stored twice is refused")
        void sameCpeTwice_isRefused() {
            // Arrange: an application is stored.
            NvdCpeProduct product = aProduct(null);

            // Act and Assert: the same CPE under another bundle id is refused.
            assertThatThrownBy(() -> productRepository.saveAndFlush(NvdCpeProduct.builder().bundleId("com.example.other")
                    .displayName("Other").cpeVendor(product.getCpeVendor()).cpeProduct("app").build()))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("nvd_cpe_products_cpe_vendor_cpe_product_uk");
        }

        @Test
        @DisplayName("A CPE vendor with characters NVD never uses is refused")
        void malformedVendor_isRefused() {
            // Act and Assert: a vendor with a colon would break the CPE string, so it is refused.
            assertThatThrownBy(() -> productRepository.saveAndFlush(NvdCpeProduct.builder().bundleId("com.example.bad")
                    .displayName("Bad").cpeVendor("bad:vendor").cpeProduct("app").build()))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("nvd_cpe_products_cpe_vendor_ck");
        }

        @Test
        @DisplayName("A CVE id stored twice is refused")
        void sameCveTwice_isRefused() {
            // Arrange: a CVE is stored.
            String cveId = aCveId();
            cveRepository.saveAndFlush(aCve(cveId));

            // Act and Assert: the same id again is refused.
            assertThatThrownBy(() -> cveRepository.saveAndFlush(aCve(cveId)))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("nvd_cves_cve_id_uk");
        }

        @Test
        @DisplayName("A CVSS version without its score and severity is refused")
        void partialCvss_isRefused() {
            // Arrange: a CVE with a version but no score.
            NvdCve cve = aCve(aCveId());
            cve.setCvssVersion("3.1");

            // Act and Assert: it is refused.
            assertThatThrownBy(() -> cveRepository.saveAndFlush(cve))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("nvd_cves_cvss_complete_ck");
        }

        @Test
        @DisplayName("The same open range stored twice is refused, its missing bounds compared as equal")
        void sameRangeTwice_isRefused() {
            // Arrange: a CVE affects every version of an application before 2.0.
            NvdCpeProduct product = aProduct(null);
            NvdCve cve = cveRepository.saveAndFlush(aCve(aCveId()));
            affectedVersionRepository.saveAndFlush(NvdCveAffectedVersion.builder().nvdCveId(cve.getId())
                    .productId(product.getId()).versionEndExcluding("2.0").build());

            // Act and Assert: the same range again is refused.
            assertThatThrownBy(() -> affectedVersionRepository.saveAndFlush(NvdCveAffectedVersion.builder()
                    .nvdCveId(cve.getId()).productId(product.getId()).versionEndExcluding("2.0").build()))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("nvd_cve_affected_versions_version_uk");
        }

        @Test
        @DisplayName("A range with two start bounds is refused")
        void twoStartBounds_areRefused() {
            // Arrange: a CVE and an application.
            NvdCpeProduct product = aProduct(null);
            NvdCve cve = cveRepository.saveAndFlush(aCve(aCveId()));

            // Act and Assert: a start that is both included and excluded is refused.
            assertThatThrownBy(() -> affectedVersionRepository.saveAndFlush(NvdCveAffectedVersion.builder()
                    .nvdCveId(cve.getId()).productId(product.getId()).versionStartIncluding("1.0")
                    .versionStartExcluding("1.1").build()))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("nvd_cve_affected_versions_one_start_ck");
        }

        @Test
        @DisplayName("An exact version with a range bound is refused")
        void exactVersionWithRange_isRefused() {
            // Arrange: a CVE and an application.
            NvdCpeProduct product = aProduct(null);
            NvdCve cve = cveRepository.saveAndFlush(aCve(aCveId()));

            // Act and Assert: an exact version that also has an end bound is refused.
            assertThatThrownBy(() -> affectedVersionRepository.saveAndFlush(NvdCveAffectedVersion.builder()
                    .nvdCveId(cve.getId()).productId(product.getId()).exactVersion("1.0")
                    .versionEndExcluding("2.0").build()))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("nvd_cve_affected_versions_exact_or_range_ck");
        }

        @Test
        @DisplayName("Deleting a CVE deletes its affected versions")
        void deletedCve_takesItsVersions() {
            // Arrange: a CVE with one affected version.
            NvdCpeProduct product = aProduct(null);
            NvdCve cve = cveRepository.saveAndFlush(aCve(aCveId()));
            affectedVersionRepository.saveAndFlush(NvdCveAffectedVersion.builder().nvdCveId(cve.getId())
                    .productId(product.getId()).exactVersion("1.0").build());

            // Act: delete the CVE.
            cveRepository.deleteById(cve.getId());
            cveRepository.flush();

            // Assert: its versions are gone.
            assertThat(affectedVersionRepository.findAllByNvdCveIdAndProductId(cve.getId(), product.getId())).isEmpty();
        }
    }

    @Nested
    @DisplayName("Finding the applications in import order")
    class FindAllInImportOrder {

        @Test
        @DisplayName("A never imported application comes before one imported earlier")
        void neverImported_comesFirst() {
            // Arrange: one application was imported, one never was.
            NvdCpeProduct imported = aProduct(Instant.parse("2026-12-01T00:00:00Z"));
            NvdCpeProduct neverImported = aProduct(null);

            // Act: read every application in import order.
            List<UUID> order = new ArrayList<>();
            for (NvdCpeProduct product : productRepository.findAllInImportOrder()) {
                order.add(product.getId());
            }

            // Assert: the never imported one comes first.
            assertThat(order.indexOf(neverImported.getId())).isLessThan(order.indexOf(imported.getId()));
        }
    }

    @Nested
    @DisplayName("Marking an application imported")
    class MarkProductImported {

        @Test
        @DisplayName("An import is stored as complete only by the window that reaches the present")
        void completeImport_isStoredOnlyAtThePresent() {
            // Arrange: an application stored its oldest window, which ends before the present.
            NvdCpeProduct product = aProduct(null);
            Instant oldestWindowEnd = Instant.parse("2026-04-20T00:00:00Z");
            cveService.markProductImported(product.getId(), oldestWindowEnd, false);
            boolean completeAfterOldestWindow =
                    productRepository.findById(product.getId()).orElseThrow().isCvesImportComplete();

            // Act: the window that ends at the run's start is stored.
            cveService.markProductImported(product.getId(), Instant.parse("2026-12-20T06:30:00Z"), true);

            // Assert: the column says incomplete after the oldest window and complete at the present.
            assertThat(completeAfterOldestWindow).isFalse();
            assertThat(productRepository.findById(product.getId()).orElseThrow().isCvesImportComplete()).isTrue();
        }
    }

    @Nested
    @DisplayName("Storing CVEs again")
    class StoreCves {

        @Test
        @DisplayName("A re-import updates the CVE and replaces its versions instead of adding rows")
        void reimport_updatesInPlace() {
            // Arrange: a CVE is imported for an application with one range.
            NvdCpeProduct product = aProduct(null);
            String cveId = aCveId();
            Instant modified = Instant.parse("2026-12-01T10:00:00Z");
            cveService.storeCves(product.getId(), List.of(anEntry(cveId, modified, List.of(endExcluding("2.0")))));

            // Act: import it twice more, NVD having moved the fixed version.
            List<NvdCveEntry> changed = List.of(anEntry(cveId, modified.plusSeconds(60), List.of(endExcluding("2.1"))));
            cveService.storeCves(product.getId(), changed);
            cveService.storeCves(product.getId(), changed);

            // Assert: one CVE row with the new time and one version row with the new range.
            List<NvdCve> rows = cveRepository.findAllByCveIdIn(List.of(cveId));
            assertThat(rows).singleElement().satisfies(row ->
                    assertThat(row.getLastModifiedAt()).isEqualTo(modified.plusSeconds(60)));
            assertThat(endBounds(affectedVersionRepository.findAllByNvdCveIdAndProductId(rows.get(0).getId(),
                    product.getId()))).containsExactly("2.1");
        }

        @Test
        @DisplayName("The versions of one application are kept when another application's are replaced")
        void otherProductVersions_areKept() {
            // Arrange: one CVE affects two applications.
            NvdCpeProduct first = aProduct(null);
            NvdCpeProduct second = aProduct(null);
            String cveId = aCveId();
            Instant modified = Instant.parse("2026-12-01T10:00:00Z");
            cveService.storeCves(first.getId(), List.of(anEntry(cveId, modified, List.of(endExcluding("2.0")))));

            // Act: import the same CVE for the second application.
            cveService.storeCves(second.getId(), List.of(anEntry(cveId, modified, List.of(endExcluding("9.0")))));

            // Assert: each application keeps its own range.
            UUID nvdCveId = cveRepository.findAllByCveIdIn(List.of(cveId)).get(0).getId();
            assertThat(endBounds(affectedVersionRepository.findAllByNvdCveIdAndProductId(nvdCveId, first.getId())))
                    .containsExactly("2.0");
            assertThat(endBounds(affectedVersionRepository.findAllByNvdCveIdAndProductId(nvdCveId, second.getId())))
                    .containsExactly("9.0");
        }
    }

    @Nested
    @DisplayName("Reading every application's CVEs for the device check")
    class FindAllApplicationCves {

        @Test
        @DisplayName("Each affected version comes with its application, its CVE id and every bound as stored")
        void storedAffectedVersions_comeWithTheirCveIdAndBounds() {
            // Arrange: one CVE affects a range of one application and an exact version of another.
            NvdCpeProduct ranged = aProduct(Instant.parse("2026-12-01T00:00:00Z"));
            NvdCpeProduct exact = aProduct(null);
            String cveId = aCveId();
            UUID nvdCveId = cveRepository.saveAndFlush(aCve(cveId)).getId();
            affectedVersionRepository.saveAndFlush(NvdCveAffectedVersion.builder().nvdCveId(nvdCveId)
                    .productId(ranged.getId()).versionStartIncluding("120.0").versionEndExcluding("120.0.6099.71")
                    .build());
            affectedVersionRepository.saveAndFlush(NvdCveAffectedVersion.builder().nvdCveId(nvdCveId)
                    .productId(exact.getId()).exactVersion("3.4.1").build());
            affectedVersionRepository.saveAndFlush(NvdCveAffectedVersion.builder().nvdCveId(nvdCveId)
                    .productId(exact.getId()).versionStartExcluding("1.0").versionEndIncluding("2.0").build());

            // Act: the whole feed is read.
            List<NvdApplicationCveProjection> applicationCves = affectedVersionRepository.findAllApplicationCves();

            // Assert: the three rows of this CVE carry their application, CVE id and bounds; the feed is global,
            // so rows of other tests are left out of the check.
            List<String> rows = new ArrayList<>();
            for (NvdApplicationCveProjection applicationCve : applicationCves) {
                if (cveId.equals(applicationCve.getCveId())) {
                    rows.add(applicationCve.getProductId() + "|" + applicationCve.getExactVersion() + "|"
                            + applicationCve.getVersionStartIncluding() + "|"
                            + applicationCve.getVersionStartExcluding() + "|"
                            + applicationCve.getVersionEndIncluding() + "|" + applicationCve.getVersionEndExcluding());
                }
            }
            assertThat(rows).containsExactlyInAnyOrder(
                    ranged.getId() + "|null|120.0|null|null|120.0.6099.71",
                    exact.getId() + "|3.4.1|null|null|null|null",
                    exact.getId() + "|null|null|1.0|2.0|null");
        }

        @Test
        @DisplayName("A CVE without affected versions, such as a rejected one, gives no row")
        void cveWithoutAffectedVersions_givesNoRow() {
            // Arrange: a CVE is stored without any affected version.
            String cveId = aCveId();
            cveRepository.saveAndFlush(aCve(cveId));

            // Act: the whole feed is read.
            List<NvdApplicationCveProjection> applicationCves = affectedVersionRepository.findAllApplicationCves();

            // Assert: no row names the CVE.
            List<String> cveIds = new ArrayList<>();
            for (NvdApplicationCveProjection applicationCve : applicationCves) {
                cveIds.add(applicationCve.getCveId());
            }
            assertThat(cveIds).doesNotContain(cveId);
        }
    }
}
