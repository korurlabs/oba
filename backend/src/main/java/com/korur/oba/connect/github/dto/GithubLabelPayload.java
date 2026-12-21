package com.korur.oba.connect.github.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * One label on a pull request.
 *
 * @param name the label's name, for example "size/override"
 */
public record GithubLabelPayload(
        String name
) {
}
