package com.korur.oba.connect.nvd.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 4. Internal
import com.korur.oba.connect.nvd.constant.NvdConstant;
import com.korur.oba.connect.nvd.dto.NvdCvePage;
import com.korur.oba.connect.nvd.helper.NvdErrorTranslator;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.connect.nvd.constant.validator.NvdCveValidatorLogConstant.*;

/**
 * Checks a page NVD sent before the import stores it or asks for the next one. A page with more CVEs
 * than asked for, or a total no real window reaches, is not NVD's answer to the query, and following
 * its total would page without end.
 */
@Component
@RequiredArgsConstructor
public class NvdCveValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(NvdCveValidator.class);

    private final LoggingService loggingService;

    /**
     * Ensures a page holds no more CVEs than asked for and its total stays within a real window's.
     *
     * @param page       the page read from NVD
     * @param cpeVendor  the application's CPE vendor
     * @param cpeProduct the application's CPE product
     */
    public void ensurePageBounded(NvdCvePage page, String cpeVendor, String cpeProduct) {
        loggingService.debug(LOG_PREFIX, LogLayer.VALIDATOR, CHECKING_PAGE, cpeVendor, cpeProduct,
                page.resultCount(), page.totalResults());
        if (page.resultCount() > NvdConstant.RESULTS_PER_PAGE
                || page.totalResults() > NvdConstant.MAX_RESULTS_PER_WINDOW) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, PAGE_TOO_LARGE, cpeVendor, cpeProduct,
                    page.resultCount(), page.totalResults());
            throw NvdErrorTranslator.unreadable();
        }
        loggingService.debug(LOG_PREFIX, LogLayer.VALIDATOR, PAGE_CHECKED, cpeVendor, cpeProduct);
    }
}
