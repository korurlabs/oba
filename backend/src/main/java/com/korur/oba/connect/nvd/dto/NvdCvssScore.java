package com.korur.oba.connect.nvd.dto;

// 3. Java SDK
import java.math.BigDecimal;

// 4. Internal
import com.korur.oba.connect.nvd.enums.NvdCvssSeverity;

/**
 * The CVSS base score of a CVE in the newest CVSS version NVD gives it.
 *
 * @param version   the CVSS version, 3.1, 4.0 or 3.0
 * @param baseScore the base score, 0.0 to 10.0 with one decimal
 * @param severity  the severity NVD gives with the score
 */
public record NvdCvssScore(String version, BigDecimal baseScore, NvdCvssSeverity severity) {
}
