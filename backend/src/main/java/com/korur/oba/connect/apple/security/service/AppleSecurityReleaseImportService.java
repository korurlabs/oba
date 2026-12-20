package com.korur.oba.connect.apple.security.service;

/**
 * Imports Apple's macOS security releases and the CVEs they fix from Apple's public pages.
 */
public interface AppleSecurityReleaseImportService {

    /**
     * Reads Apple's releases and builds, stores what is new, then reads and stores the CVEs of the
     * releases still missing them, a bounded number per run.
     */
    void importReleases();
}
