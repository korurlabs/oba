package com.korur.oba.connect.nvd.dto;

// 3. Java SDK
import java.util.List;

/**
 * One page of NVD's answer for one application.
 *
 * @param totalResults  how many CVEs NVD has for the whole query, over every page
 * @param resultCount   how many CVEs this page held, the malformed ones included
 * @param cves          the CVEs read from the page
 * @param skippedCveIds the CVEs left out because NVD sent them in a shape the import cannot trust
 */
public record NvdCvePage(int totalResults, int resultCount, List<NvdCveEntry> cves, List<String> skippedCveIds) {
}
