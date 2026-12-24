package com.korur.oba.connect.nvd.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.util.List;

// 4. Internal
import com.korur.oba.connect.nvd.client.NvdClient;
import com.korur.oba.connect.nvd.constant.NvdConstant;
import com.korur.oba.connect.nvd.dto.NvdCveImportResult;
import com.korur.oba.connect.nvd.dto.NvdCvePage;
import com.korur.oba.connect.nvd.entity.NvdCpeProduct;
import com.korur.oba.connect.nvd.helper.NvdErrorTranslator;
import com.korur.oba.connect.nvd.repository.NvdCpeProductRepository;
import com.korur.oba.connect.nvd.service.NvdCveImportService;
import com.korur.oba.connect.nvd.service.NvdCveService;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.connect.nvd.constant.service.NvdCveServiceLogConstant.*;

/**
 * Imports the CVEs of the mapped applications from NVD. Calls to NVD run outside any transaction; each
 * page is stored in its own short transaction in {@link NvdCveService}, and an application's import
 * time moves to the end of a window only once every page of the window is stored, so a run that stops
 * anywhere loses nothing: the next run reads the unfinished window again. The import counts as complete
 * only when the window that ends at the run's start is stored. A failing application is
 * skipped for this run; NVD's rate limit stops the run, because every further call would fail too.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-24
 */
@Service
@RequiredArgsConstructor
public class NvdCveImportServiceImpl implements NvdCveImportService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(NvdCveImportServiceImpl.class);

    private final NvdClient client;
    private final NvdCveService cveService;
    private final NvdCpeProductRepository productRepository;
    private final Clock clock;
    private final LoggingService loggingService;

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void importCves() {
        // Import every change NVD made up to now.
        Instant now = clock.instant();
        // Pick the applications, the never imported and the longest waiting first.
        List<NvdCpeProduct> products = productRepository.findAllInImportOrder();
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, IMPORTING_CVES, products.size(), now);
        // Read and store each application's changes, window by window, within the run's requests.
        NvdCveImportResult result = importProducts(products, now);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, CVES_IMPORTED, products.size(), result.requests(),
                result.storedCves(), result.failedProducts());
    }

    private NvdCveImportResult importProducts(List<NvdCpeProduct> products, Instant now) {
        int requests = 0;
        int storedCves = 0;
        int failedProducts = 0;
        for (NvdCpeProduct product : products) {
            if (requests >= NvdConstant.MAX_REQUESTS_PER_RUN) {
                break;
            }
            Instant windowStart;
            if (product.getCvesModifiedThrough() == null) {
                windowStart = now.minus(NvdConstant.FIRST_IMPORT_LOOKBACK);
            } else {
                windowStart = product.getCvesModifiedThrough().minus(NvdConstant.WINDOW_OVERLAP);
            }
            try {
                while (windowStart.isBefore(now) && requests < NvdConstant.MAX_REQUESTS_PER_RUN) {
                    Instant windowEnd = windowStart.plus(NvdConstant.MAX_WINDOW);
                    if (windowEnd.isAfter(now)) {
                        windowEnd = now;
                    }
                    int startIndex = 0;
                    boolean morePages = true;
                    while (morePages) {
                        NvdCvePage page = client.fetchCvePage(product.getCpeVendor(), product.getCpeProduct(),
                                windowStart, windowEnd, startIndex);
                        requests++;
                        storedCves += cveService.storeCves(product.getId(), page.cves());
                        startIndex += page.resultCount();
                        // An empty page ends the window even when NVD's total says more, so paging always ends.
                        morePages = page.resultCount() > 0 && startIndex < page.totalResults();
                    }
                    // Only the window that ends at the run's start completes the import.
                    cveService.markProductImported(product.getId(), windowEnd, windowEnd.equals(now));
                    windowStart = windowEnd;
                }
            } catch (ApplicationException exception) {
                if (NvdErrorTranslator.isRateLimited(exception)) {
                    throw exception;
                }
                // The client logged the failure at error; the application waits for the next run.
                failedProducts++;
                loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, PRODUCT_SKIPPED, product.getCpeVendor(),
                        product.getCpeProduct(), exception.getErrorCode());
            } catch (RuntimeException exception) {
                // Unexpected, so logged with its stack trace; the other applications are still imported.
                failedProducts++;
                loggingService.error(LOG_PREFIX, LogLayer.SERVICE, PRODUCT_IMPORT_FAILED, exception,
                        product.getCpeVendor(), product.getCpeProduct());
            }
        }
        return new NvdCveImportResult(requests, storedCves, failedProducts);
    }
}
