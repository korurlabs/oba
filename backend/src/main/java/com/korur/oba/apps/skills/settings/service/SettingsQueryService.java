package com.korur.oba.apps.skills.settings.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.settings.entity.Settings;

/**
 * Reads the {@link Settings} of an organization's versions.
 *
 * Called by the render and release domains to load the settings of a version.
 */
public interface SettingsQueryService {

    /**
     * Loads the settings of one version of the organization.
     *
     * @param organizationId the organization of the version
     * @param versionId      the version
     * @return the settings; empty when the version has none or belongs to another organization
     */
    Optional<Settings> getEntityByVersionId(UUID organizationId, UUID versionId);
}
