package com.korur.oba.connect.apple.security.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.connect.apple.helper.AppleErrorTranslator;
import com.korur.oba.connect.apple.security.constant.AppleSecurityReleaseConstant;
import com.korur.oba.connect.apple.security.dto.AppleSecurityReleaseEntry;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.connect.apple.security.constant.validator.AppleSecurityReleaseValidatorLogConstant.*;

/**
 * Checks what the import read from Apple before it is stored or followed. A page that lists no
 * macOS release has changed its shape, and storing nothing from it would hide that, so it is refused
 * like a page that lists more than any real one does.
 */
@Component
@RequiredArgsConstructor
public class AppleSecurityReleaseValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AppleSecurityReleaseValidator.class);

    private final LoggingService loggingService;

    /**
     * Ensures the security releases page listed at least one and not too many macOS releases.
     *
     * @param releases the releases read from the page
     */
    public void ensureReleasesListed(List<AppleSecurityReleaseEntry> releases) {
        loggingService.debug(LOG_PREFIX, LogLayer.VALIDATOR, CHECKING_RELEASES, releases.size());
        if (releases.isEmpty()) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, NO_RELEASES_LISTED);
            throw AppleErrorTranslator.unreadable();
        }
        if (releases.size() > AppleSecurityReleaseConstant.MAX_RELEASES_PER_PAGE) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, TOO_MANY_RELEASES,
                    AppleSecurityReleaseConstant.MAX_RELEASES_PER_PAGE);
            throw AppleErrorTranslator.unreadable();
        }
        loggingService.debug(LOG_PREFIX, LogLayer.VALIDATOR, RELEASES_CHECKED, releases.size());
    }

}
