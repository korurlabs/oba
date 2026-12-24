package com.korur.oba.connect.nvd.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.nvd.constant.NvdConstant;
import com.korur.oba.connect.nvd.dto.NvdAffectedVersion;
import com.korur.oba.connect.nvd.dto.NvdCveEntry;
import com.korur.oba.connect.nvd.dto.NvdCvssScore;
import com.korur.oba.connect.nvd.entity.NvdCpeProduct;
import com.korur.oba.connect.nvd.entity.NvdCve;
import com.korur.oba.connect.nvd.entity.NvdCveAffectedVersion;
import com.korur.oba.connect.nvd.enums.NvdCvssSeverity;
import com.korur.oba.connect.nvd.repository.NvdCpeProductRepository;
import com.korur.oba.connect.nvd.repository.NvdCveAffectedVersionRepository;
import com.korur.oba.connect.nvd.repository.NvdCveRepository;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Pins that storing NVD's CVEs is idempotent: a known CVE is updated in place instead of stored again,
 * the application's affected versions are replaced rather than added to, an older state never
 * overwrites a newer one, and every write takes the import lock before it reads.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Storing NVD's CVEs")
class NvdCveServiceImplUnitTest {

    private static final UUID PRODUCT_ID = UUID.randomUUID();
    private static final Instant MODIFIED = Instant.parse("2026-12-01T10:00:00Z");
    private static final NvdAffectedVersion BEFORE_151 =
            new NvdAffectedVersion(null, null, null, null, "151.0.7922.72");

    @Mock
    private NvdCveRepository cveRepository;

    @Mock
    private NvdCveAffectedVersionRepository affectedVersionRepository;

    @Mock
    private NvdCpeProductRepository productRepository;

    @Mock
    private LoggingService loggingService;

    private NvdCveServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new NvdCveServiceImpl(cveRepository, affectedVersionRepository, productRepository, loggingService);
    }

    private static NvdCveEntry aCve(String cveId, Instant lastModifiedAt, String description) {
        return new NvdCveEntry(cveId, Instant.parse("2026-11-01T10:00:00Z"), lastModifiedAt, "Analyzed",
                new NvdCvssScore("3.1", new BigDecimal("8.8"), NvdCvssSeverity.HIGH), description, List.of(BEFORE_151));
    }

    private void saveAllAssignsIds() {
        when(cveRepository.saveAll(anyList())).thenAnswer(invocation -> {
            List<NvdCve> rows = invocation.getArgument(0);
            for (NvdCve row : rows) {
                if (row.getId() == null) {
                    row.setId(UUID.randomUUID());
                }
            }
            return rows;
        });
    }

    @Nested
    @DisplayName("Storing CVEs")
    class StoreCves {

        @Test
        @DisplayName("A new CVE is stored with its affected versions after the import lock is taken")
        void newCve_isStoredWithItsVersions() {
            // Arrange: nothing is stored yet.
            when(cveRepository.findAllByCveIdIn(anyCollection())).thenReturn(List.of());
            saveAllAssignsIds();

            // Act: store one CVE.
            int stored = service.storeCves(PRODUCT_ID, List.of(aCve("CVE-2026-17720", MODIFIED, "Heap overflow")));

            // Assert: the lock comes first, then the CVE and its version are saved for the application.
            assertThat(stored).isEqualTo(1);
            @SuppressWarnings("unchecked")
            ArgumentCaptor<List<NvdCve>> cves = ArgumentCaptor.forClass(List.class);
            verify(cveRepository).saveAll(cves.capture());
            assertThat(cves.getValue()).singleElement().satisfies(cve -> {
                assertThat(cve.getCvssVersion()).isEqualTo("3.1");
                assertThat(cve.getCvssBaseScore()).isEqualByComparingTo("8.8");
                assertThat(cve.getCvssSeverity()).isEqualTo(NvdCvssSeverity.HIGH);
            });
            InOrder order = inOrder(cveRepository);
            order.verify(cveRepository).lockImport(NvdConstant.IMPORT_LOCK_KEY);
            order.verify(cveRepository).findAllByCveIdIn(anyCollection());
            @SuppressWarnings("unchecked")
            ArgumentCaptor<List<NvdCveAffectedVersion>> versions = ArgumentCaptor.forClass(List.class);
            verify(affectedVersionRepository).saveAll(versions.capture());
            assertThat(versions.getValue()).singleElement().satisfies(version -> {
                assertThat(version.getProductId()).isEqualTo(PRODUCT_ID);
                assertThat(version.getVersionEndExcluding()).isEqualTo("151.0.7922.72");
            });
        }

        @Test
        @DisplayName("A known CVE is updated in place and its versions of the application are replaced")
        void knownCve_isUpdatedAndVersionsReplaced() {
            // Arrange: the CVE is stored with an older description.
            NvdCve known = NvdCve.builder().id(UUID.randomUUID()).cveId("CVE-2026-17720")
                    .lastModifiedAt(MODIFIED.minusSeconds(60)).description("Old text").build();
            when(cveRepository.findAllByCveIdIn(anyCollection())).thenReturn(List.of(known));
            saveAllAssignsIds();

            // Act: store NVD's newer state.
            service.storeCves(PRODUCT_ID, List.of(aCve("CVE-2026-17720", MODIFIED, "New text")));

            // Assert: the same row carries the new text, and the old versions are deleted before the new ones.
            assertThat(known.getDescription()).isEqualTo("New text");
            assertThat(known.getLastModifiedAt()).isEqualTo(MODIFIED);
            @SuppressWarnings("unchecked")
            ArgumentCaptor<Collection<UUID>> deleted = ArgumentCaptor.forClass(Collection.class);
            InOrder order = inOrder(affectedVersionRepository);
            order.verify(affectedVersionRepository).deleteAllByProductIdAndNvdCveIdIn(eq(PRODUCT_ID), deleted.capture());
            order.verify(affectedVersionRepository).saveAll(anyList());
            assertThat(deleted.getValue()).containsExactly(known.getId());
        }

        @Test
        @DisplayName("A CVE in an older state than the stored one is left as it is")
        void olderState_isSkipped() {
            // Arrange: the CVE is stored in a newer state.
            NvdCve known = NvdCve.builder().id(UUID.randomUUID()).cveId("CVE-2026-17720")
                    .lastModifiedAt(MODIFIED.plusSeconds(60)).description("Newest text").build();
            when(cveRepository.findAllByCveIdIn(anyCollection())).thenReturn(List.of(known));
            saveAllAssignsIds();

            // Act: store an older state.
            int stored = service.storeCves(PRODUCT_ID, List.of(aCve("CVE-2026-17720", MODIFIED, "Old text")));

            // Assert: nothing changes and no version is deleted.
            assertThat(stored).isZero();
            assertThat(known.getDescription()).isEqualTo("Newest text");
            verify(affectedVersionRepository, never()).deleteAllByProductIdAndNvdCveIdIn(any(), anyCollection());
        }

        @Test
        @DisplayName("A CVE sent twice is stored once")
        void sameCveTwice_isStoredOnce() {
            // Arrange: nothing is stored yet.
            when(cveRepository.findAllByCveIdIn(anyCollection())).thenReturn(List.of());
            saveAllAssignsIds();

            // Act: store the same CVE twice in one call.
            int stored = service.storeCves(PRODUCT_ID, List.of(aCve("CVE-2026-17720", MODIFIED, "Text"),
                    aCve("CVE-2026-17720", MODIFIED, "Text")));

            // Assert: one row is saved.
            assertThat(stored).isEqualTo(1);
            @SuppressWarnings("unchecked")
            ArgumentCaptor<List<NvdCve>> saved = ArgumentCaptor.forClass(List.class);
            verify(cveRepository).saveAll(saved.capture());
            assertThat(saved.getValue()).hasSize(1);
        }
    }

    @Nested
    @DisplayName("Marking an application imported")
    class MarkProductImported {

        @Test
        @DisplayName("The import time moves forward after the lock is taken")
        void laterTime_movesForward() {
            // Arrange: the application was imported up to an earlier time.
            NvdCpeProduct product = NvdCpeProduct.builder().id(PRODUCT_ID).cvesModifiedThrough(MODIFIED).build();
            when(productRepository.findById(PRODUCT_ID)).thenReturn(Optional.of(product));

            // Act: mark it imported up to a later time.
            service.markProductImported(PRODUCT_ID, MODIFIED.plusSeconds(3600), true);

            // Assert: the lock comes first and the time moved.
            InOrder order = inOrder(cveRepository, productRepository);
            order.verify(cveRepository).lockImport(NvdConstant.IMPORT_LOCK_KEY);
            order.verify(productRepository).findById(PRODUCT_ID);
            assertThat(product.getCvesModifiedThrough()).isEqualTo(MODIFIED.plusSeconds(3600));
            assertThat(product.isCvesImportComplete()).isTrue();
        }

        @Test
        @DisplayName("A window that ends before the present marks the import incomplete")
        void windowBeforeThePresent_marksIncomplete() {
            // Arrange: the application's last import had reached the present.
            NvdCpeProduct product = NvdCpeProduct.builder().id(PRODUCT_ID).cvesModifiedThrough(MODIFIED)
                    .cvesImportComplete(true).build();
            when(productRepository.findById(PRODUCT_ID)).thenReturn(Optional.of(product));

            // Act: a catch-up window that does not reach the present is marked.
            service.markProductImported(PRODUCT_ID, MODIFIED.plusSeconds(3600), false);

            // Assert: the time moved and the newer changes are known to be missing.
            assertThat(product.getCvesModifiedThrough()).isEqualTo(MODIFIED.plusSeconds(3600));
            assertThat(product.isCvesImportComplete()).isFalse();
        }

        @Test
        @DisplayName("An earlier time than the stored one changes nothing")
        void earlierTime_changesNothing() {
            // Arrange: another pod already imported the application further.
            NvdCpeProduct product = NvdCpeProduct.builder().id(PRODUCT_ID).cvesModifiedThrough(MODIFIED)
                    .cvesImportComplete(true).build();
            when(productRepository.findById(PRODUCT_ID)).thenReturn(Optional.of(product));

            // Act: mark it imported up to an earlier time, by a window that ends before the present.
            service.markProductImported(PRODUCT_ID, MODIFIED.minusSeconds(3600), false);

            // Assert: the time and the complete import stay.
            assertThat(product.getCvesModifiedThrough()).isEqualTo(MODIFIED);
            assertThat(product.isCvesImportComplete()).isTrue();
        }

        @Test
        @DisplayName("A first import sets the time")
        void firstImport_setsTheTime() {
            // Arrange: the application was never imported.
            NvdCpeProduct product = NvdCpeProduct.builder().id(PRODUCT_ID).build();
            when(productRepository.findById(PRODUCT_ID)).thenReturn(Optional.of(product));

            // Act: mark it imported.
            service.markProductImported(PRODUCT_ID, MODIFIED, false);

            // Assert: the time is set, and the import is not complete yet.
            assertThat(product.getCvesModifiedThrough()).isEqualTo(MODIFIED);
            assertThat(product.isCvesImportComplete()).isFalse();
        }
    }
}
