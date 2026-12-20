package com.korur.oba.connect.nvd.dto;

/**
 * What one run of the NVD import did.
 *
 * @param requests       how many pages it asked NVD for
 * @param storedCves     how many CVEs it stored or updated
 * @param failedProducts how many applications it could not import this run
 */
public record NvdCveImportResult(int requests, int storedCves, int failedProducts) {
}
