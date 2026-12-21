package com.korur.oba.shrine.device.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * Purpose:
 * One entry of the ErrorChain a Mac sent with a failed command: the error domain and its code.
 *
 * Bigger picture:
 * Only the domain and the code leave the stored ErrorChain. The descriptions are the Mac's own text and
 * may name local paths or accounts, so they stay stored.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 * @param domain the error domain Apple names, such as MCMDMErrorDomain
 * @param code   the error code within that domain
 */
public record DeviceErrorChainEntry(String domain, long code) {
}
