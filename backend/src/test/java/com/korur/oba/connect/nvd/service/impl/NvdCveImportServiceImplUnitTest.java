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

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.nvd.client.NvdClient;
import com.korur.oba.connect.nvd.dto.NvdCveEntry;
import com.korur.oba.connect.nvd.dto.NvdCvePage;
import com.korur.oba.connect.nvd.entity.NvdCpeProduct;
import com.korur.oba.connect.nvd.helper.NvdErrorTranslator;
import com.korur.oba.connect.nvd.repository.NvdCpeProductRepository;
import com.korur.oba.connect.nvd.service.NvdCveService;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Pins how the import walks NVD: windows of at most 120 days from an application's last import (a
 * year back the first time), every page of a window before its end is recorded, the import complete
 * only once the window that ends at the run's start is stored, a bounded number of
 * requests per run, a failing application skipped and NVD's rate limit ending the run.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-24
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Importing CVEs from NVD")
class NvdCveImportServiceImplUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-20T06:30:00Z");

    @Mock
    private NvdClient client;

    @Mock
    private NvdCveService cveService;

    @Mock
    private NvdCpeProductRepository productRepository;

    @Mock
    private LoggingService loggingService;

    private NvdCveImportServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new NvdCveImportServiceImpl(client, cveService, productRepository, Clock.fixed(NOW, ZoneOffset.UTC),
                loggingService);
    }

    private static NvdCpeProduct aProduct(String cpeProduct, Instant cvesModifiedThrough) {
        return NvdCpeProduct.builder().id(UUID.randomUUID()).bundleId("com.example." + cpeProduct)
                .cpeVendor("vendor").cpeProduct(cpeProduct).cvesModifiedThrough(cvesModifiedThrough).build();
    }

    private static NvdCvePage aPage(int resultCount, int totalResults) {
        return new NvdCvePage(totalResults, resultCount, List.<NvdCveEntry>of(), List.of());
    }

    @Nested
    @DisplayName("Running an import")
    class ImportCves {

        @Test
        @DisplayName("A first import reads a year back in windows of at most 120 days, each recorded at its end")
        void firstImport_readsAYearInWindows() {
            // Arrange: one application never imported, every window one empty page.
            NvdCpeProduct product = aProduct("app", null);
            when(productRepository.findAllInImportOrder()).thenReturn(List.of(product));
            when(client.fetchCvePage(anyString(), anyString(), any(), any(), anyInt())).thenReturn(aPage(0, 0));

            // Act: run the import.
            service.importCves();

            // Assert: four windows from a year ago to now, each marked imported in order, only the last complete.
            Instant start = NOW.minus(Duration.ofDays(365));
            InOrder order = inOrder(client, cveService);
            order.verify(client).fetchCvePage("vendor", "app", start, start.plus(Duration.ofDays(120)), 0);
            order.verify(cveService).markProductImported(product.getId(), start.plus(Duration.ofDays(120)), false);
            order.verify(client).fetchCvePage("vendor", "app", start.plus(Duration.ofDays(120)),
                    start.plus(Duration.ofDays(240)), 0);
            order.verify(cveService).markProductImported(product.getId(), start.plus(Duration.ofDays(240)), false);
            order.verify(client).fetchCvePage("vendor", "app", start.plus(Duration.ofDays(240)),
                    start.plus(Duration.ofDays(360)), 0);
            order.verify(cveService).markProductImported(product.getId(), start.plus(Duration.ofDays(360)), false);
            order.verify(client).fetchCvePage("vendor", "app", start.plus(Duration.ofDays(360)), NOW, 0);
            order.verify(cveService).markProductImported(product.getId(), NOW, true);
        }

        @Test
        @DisplayName("A later import starts an hour before the last one ended and pages through NVD's total")
        void laterImport_pagesThroughTheWindow() {
            // Arrange: imported a day ago; NVD has 700 changes, 500 then 200.
            Instant lastImport = NOW.minus(Duration.ofDays(1));
            NvdCpeProduct product = aProduct("app", lastImport);
            when(productRepository.findAllInImportOrder()).thenReturn(List.of(product));
            Instant start = lastImport.minus(Duration.ofHours(1));
            when(client.fetchCvePage("vendor", "app", start, NOW, 0)).thenReturn(aPage(500, 700));
            when(client.fetchCvePage("vendor", "app", start, NOW, 500)).thenReturn(aPage(200, 700));

            // Act: run the import.
            service.importCves();

            // Assert: both pages are stored before the window is marked imported.
            InOrder order = inOrder(client, cveService);
            order.verify(client).fetchCvePage("vendor", "app", start, NOW, 0);
            order.verify(cveService).storeCves(eq(product.getId()), any());
            order.verify(client).fetchCvePage("vendor", "app", start, NOW, 500);
            order.verify(cveService).storeCves(eq(product.getId()), any());
            order.verify(cveService).markProductImported(product.getId(), NOW, true);
        }

        @Test
        @DisplayName("An empty page ends the window even when NVD's total says more")
        void emptyPage_endsTheWindow() {
            // Arrange: NVD claims 700 changes but sends none.
            NvdCpeProduct product = aProduct("app", NOW.minus(Duration.ofDays(1)));
            when(productRepository.findAllInImportOrder()).thenReturn(List.of(product));
            when(client.fetchCvePage(anyString(), anyString(), any(), any(), anyInt())).thenReturn(aPage(0, 700));

            // Act: run the import.
            service.importCves();

            // Assert: one request, and the window is done.
            verify(client, times(1)).fetchCvePage(anyString(), anyString(), any(), any(), anyInt());
            verify(cveService).markProductImported(product.getId(), NOW, true);
        }

        @Test
        @DisplayName("A run stops starting windows after 30 requests and leaves the rest for the next run")
        void requestBudget_endsTheRun() {
            // Arrange: forty applications never imported, every window one empty page.
            List<NvdCpeProduct> products = new ArrayList<>();
            for (int index = 0; index < 40; index++) {
                products.add(aProduct("app" + index, null));
            }
            when(productRepository.findAllInImportOrder()).thenReturn(products);
            when(client.fetchCvePage(anyString(), anyString(), any(), any(), anyInt())).thenReturn(aPage(0, 0));

            // Act: run the import.
            service.importCves();

            // Assert: exactly 30 requests, and the last applications are not touched.
            verify(client, times(30)).fetchCvePage(anyString(), anyString(), any(), any(), anyInt());
            verify(cveService, never()).markProductImported(eq(products.get(39).getId()), any(), anyBoolean());
        }

        @Test
        @DisplayName("A first import that stops after its oldest window is recorded as not complete")
        void firstImportStoppedAfterOneWindow_isNotComplete() {
            // Arrange: NVD answers the oldest window and fails on the next one.
            NvdCpeProduct product = aProduct("app", null);
            when(productRepository.findAllInImportOrder()).thenReturn(List.of(product));
            Instant start = NOW.minus(Duration.ofDays(365));
            when(client.fetchCvePage("vendor", "app", start, start.plus(Duration.ofDays(120)), 0))
                    .thenReturn(aPage(0, 0));
            when(client.fetchCvePage("vendor", "app", start.plus(Duration.ofDays(120)),
                    start.plus(Duration.ofDays(240)), 0)).thenThrow(NvdErrorTranslator.unreachable());

            // Act: run the import.
            service.importCves();

            // Assert: only the oldest window is recorded, and not as a complete import.
            verify(cveService).markProductImported(product.getId(), start.plus(Duration.ofDays(120)), false);
            verify(cveService, never()).markProductImported(eq(product.getId()), any(), eq(true));
        }

        @Test
        @DisplayName("A failing application is skipped and the next one is still imported")
        void failingProduct_isSkipped() {
            // Arrange: NVD fails for the first application and answers for the second.
            NvdCpeProduct failing = aProduct("failing", NOW.minus(Duration.ofDays(1)));
            NvdCpeProduct working = aProduct("working", NOW.minus(Duration.ofDays(1)));
            when(productRepository.findAllInImportOrder()).thenReturn(List.of(failing, working));
            when(client.fetchCvePage(eq("vendor"), eq("failing"), any(), any(), anyInt()))
                    .thenThrow(NvdErrorTranslator.unreachable());
            when(client.fetchCvePage(eq("vendor"), eq("working"), any(), any(), anyInt())).thenReturn(aPage(0, 0));

            // Act: run the import.
            service.importCves();

            // Assert: only the working one is marked imported.
            verify(cveService, never()).markProductImported(eq(failing.getId()), any(), anyBoolean());
            verify(cveService).markProductImported(working.getId(), NOW, true);
        }

        @Test
        @DisplayName("NVD's rate limit ends the run, since every further call would fail too")
        void rateLimit_endsTheRun() {
            // Arrange: NVD's rate limit is reached on the first application.
            NvdCpeProduct first = aProduct("first", NOW.minus(Duration.ofDays(1)));
            NvdCpeProduct second = aProduct("second", NOW.minus(Duration.ofDays(1)));
            when(productRepository.findAllInImportOrder()).thenReturn(List.of(first, second));
            when(client.fetchCvePage(eq("vendor"), eq("first"), any(), any(), anyInt()))
                    .thenThrow(NvdErrorTranslator.fromStatus(403));

            // Act and Assert: the run fails with the rate limit and the second application is not asked for.
            assertThatThrownBy(() -> service.importCves()).isInstanceOf(ApplicationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "NVD_UPS_003");
            verify(client, never()).fetchCvePage(eq("vendor"), eq("second"), any(), any(), anyInt());
        }
    }
}
