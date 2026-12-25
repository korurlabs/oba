package com.korur.oba.shrine.access.repository.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

// 2. Third-party
import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.access.entity.OrganizationGroup;
import com.korur.oba.shrine.access.repository.OrganizationGroupRepository;
import com.korur.oba.support.ObaIntegrationTest;

/**
 * Purpose:
 * Runs the organization group lookups against the Flyway-migrated
 * PostgreSQL schema.
 *
 * Bigger picture:
 * A deleted group is hidden by the soft delete of the entity and a group of
 * another organization by the organization condition, which a mock cannot
 * check. Each test creates its own organizations and removes them in the
 * cleanup, so a database shared with a running backend is not disturbed.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
class OrganizationGroupRepositoryIT extends ObaIntegrationTest {

    @Autowired
    private OrganizationGroupRepository organizationGroupRepository;

    @Autowired
    private JdbcTemplate jdbc;

    private final List<UUID> organizationIds = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        // Removing an organization removes its groups with it.
        for (UUID id : organizationIds) {
            jdbc.update("DELETE FROM shrine.organizations WHERE id = ?", id);
        }
    }

    @Nested
    @DisplayName("findByOrganization_IdAndIdIn: which of the given groups are live groups of the organization")
    class FindByOrganizationIdAndIdIn {

        @Test
        @DisplayName("Only the live groups of the organization come back")
        void liveGroupsOfTheOrganization_comeBack() {
            // Arrange
            // A live group, a deleted group and a group of another organization, and an ID no group has.
            UUID organizationId = insertOrganization();
            UUID liveGroup = insertGroup(organizationId, false);
            UUID deletedGroup = insertGroup(organizationId, true);
            UUID foreignGroup = insertGroup(insertOrganization(), false);
            UUID unknownGroup = UUID.randomUUID();

            // Act: ask which of them are live groups of the organization.
            List<OrganizationGroup> liveGroups = organizationGroupRepository.findByOrganization_IdAndIdIn(
                    organizationId, List.of(liveGroup, deletedGroup, foreignGroup, unknownGroup));

            // Assert: only the live group of the organization.
            assertThat(liveGroups).extracting(OrganizationGroup::getId).containsExactly(liveGroup);
        }
    }

    private UUID insertOrganization() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO shrine.organizations (id, name, status) VALUES (?, ?, 'ACTIVE')",
                id, "itest " + id);
        organizationIds.add(id);
        return id;
    }

    private UUID insertGroup(UUID organization, boolean deleted) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO shrine.organization_groups (id, organization_id, name, type, deleted)
                VALUES (?, ?, ?, CAST('CUSTOM' AS shrine_organization_group_type_enum), ?)
                """, id, organization, "group " + id, deleted);
        return id;
    }
}
