package com.korur.oba.connect.nvd.service;

/**
 * Imports the CVEs of the mapped applications from NVD.
 */
public interface NvdCveImportService {

    /**
     * Reads, for each application, the CVEs NVD changed since its last import, in windows NVD allows,
     * and stores them, within a bounded number of requests per run.
     */
    void importCves();
}
