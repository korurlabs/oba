package com.korur.oba.shrine.document.dto.embedded.importrun;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * Purpose:
 * One file an import run could not copy, stored inside the run report.
 *
 * Bigger picture:
 * The run continues past a failed file, so the administrator reads the path and reason here and
 * reruns.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-16
 * @updated 2026-12-16
 */
public record DocumentImportFailure(String path, String reason) {
}
