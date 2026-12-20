package com.korur.oba.connect.apple.security.service;

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.security.dto.AppleSecurityReleaseEntry;

/**
 * Stores Apple's macOS security releases and the CVEs they fix. Both writes can be repeated with the
 * same input without changing the stored data, so a re-run import or two pods importing at once
 * store every release and CVE once.
 */
public interface AppleSecurityReleaseService {

    /**
     * Stores the releases not known yet, and fills or corrects the build and the security notes
     * address of known ones.
     *
     * @param releases the releases of Apple's page
     * @param builds   the current builds keyed by version
     * @return how many releases were new
     */
    int storeReleases(List<AppleSecurityReleaseEntry> releases, Map<String, String> builds);

    /**
     * Stores the CVEs of a release that are not stored yet, and records when its notes were read. A
     * release that no longer exists is left alone.
     *
     * @param releaseId the release
     * @param cveIds    the CVE ids its security notes list now
     * @return how many CVEs were new
     */
    int storeCves(UUID releaseId, Set<String> cveIds);
}
