package com.korur.oba.connect.apple.security.dto;

// 3. Java SDK
import java.time.LocalDate;

/**
 * One macOS release as Apple's security releases page lists it.
 *
 * @param productVersion the version a Mac reports once updated, such as 26.7.4
 * @param majorVersion   the major version, such as 26
 * @param releaseDate    the day Apple released it
 * @param advisoryUrl    the security notes page; null when Apple published no CVE entries for it
 */
public record AppleSecurityReleaseEntry(String productVersion, int majorVersion, LocalDate releaseDate,
                                        String advisoryUrl) {
}
