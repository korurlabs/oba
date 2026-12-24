package com.korur.oba.connect.nvd.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.nvd.dto.NvdApplicationCvesEntry;
import com.korur.oba.connect.nvd.dto.projection.NvdApplicationCveProjection;
import com.korur.oba.connect.nvd.entity.NvdCpeProduct;
import com.korur.oba.connect.nvd.mapper.NvdCveMapper;
import com.korur.oba.connect.nvd.repository.NvdCpeProductRepository;
import com.korur.oba.connect.nvd.repository.NvdCveAffectedVersionRepository;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Pins that the feed is read for every application in two queries and handed to the mapper whole.
 *
 * Bigger picture:
 * The device check reads the feed once per organization; a read per application or per Mac would multiply.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Reading the NVD application CVE feed")
class NvdCveQueryServiceImplUnitTest {

    // Answers the applications.
    @Mock
    private NvdCpeProductRepository productRepository;

    // Answers the affected versions.
    @Mock
    private NvdCveAffectedVersionRepository affectedVersionRepository;

    // Puts the entries together.
    @Mock
    private NvdCveMapper cveMapper;

    // Takes the logs, which the tests do not check.
    @Mock
    private LoggingService loggingService;

    // The service under test.
    private NvdCveQueryServiceImpl service;

    /**
     * Purpose:
     * Builds the service over the mocks.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     */
    @BeforeEach
    void setUp() {
        service = new NvdCveQueryServiceImpl(productRepository, affectedVersionRepository, cveMapper, loggingService);
    }

    /**
     * Purpose:
     * Listing every application of the feed with its CVEs.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     */
    @Nested
    @DisplayName("Reading every application of the feed with its CVEs")
    class ListApplicationCves {

        @Test
        @DisplayName("The applications, then all affected versions, are read in two queries and mapped together")
        void wholeFeed_isMappedFromTwoReads() {
            // Arrange: two applications in import order and one affected version.
            List<NvdCpeProduct> products = List.of(
                    NvdCpeProduct.builder().id(UUID.randomUUID()).bundleId("com.google.Chrome").build(),
                    NvdCpeProduct.builder().id(UUID.randomUUID()).bundleId("us.zoom.xos").build());
            List<NvdApplicationCveProjection> applicationCves = List.of(mock(NvdApplicationCveProjection.class));
            when(productRepository.findAllInImportOrder()).thenReturn(products);
            when(affectedVersionRepository.findAllApplicationCves()).thenReturn(applicationCves);
            List<NvdApplicationCvesEntry> mapped = List.of(
                    new NvdApplicationCvesEntry("com.google.Chrome", false, null, List.of()),
                    new NvdApplicationCvesEntry("us.zoom.xos", false, null, List.of()));
            when(cveMapper.toApplicationCvesEntries(products, applicationCves)).thenReturn(mapped);

            // Act: the feed is read.
            List<NvdApplicationCvesEntry> entries = service.listApplicationCves();

            // Assert: the applications are read before their versions, nothing else is queried, and the mapper's
            // entries come back as they are.
            InOrder order = inOrder(productRepository, affectedVersionRepository);
            order.verify(productRepository).findAllInImportOrder();
            order.verify(affectedVersionRepository).findAllApplicationCves();
            verifyNoMoreInteractions(productRepository, affectedVersionRepository);
            assertThat(entries).containsExactlyElementsOf(mapped);
        }
    }
}
