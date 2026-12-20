package com.korur.oba.apps.kaya.identity.integration;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.identity.service.KayaUserQueryService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.support.ObaIntegrationTest;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Purpose:
 * Proves against the migrated database that a person who left the platform keeps their name on
 * history, while the live lookup still leaves them out.
 *
 * Bigger picture:
 * A deleted user is hidden by the soft delete filter of every derived query, so only the native
 * lookup behind {@link KayaUserQueryService#getDisplayNamesIncludingDeleted} reaches the row. A mock
 * cannot show that, so this test reads real rows.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-20
 * @updated 2026-12-20
 */
class KayaUserDisplayNameIT extends ObaIntegrationTest {

    @Autowired
    private KayaUserQueryService kayaUserQueryService;

    @Test
    @DisplayName("A person who left keeps their name on history, and the live lookup leaves them out")
    void deletedPerson_keepsTheNameOnHistory() {
        // Arrange
        // One person with a name left the platform, one person without a profile name is still there,
        // and one id names nobody.
        Organization organization = createOrganization();
        User leftPerson = createUser();
        jdbcTemplate.update("UPDATE shrine.users SET first_name = 'Ada', last_name = 'Lovelace' WHERE id = ?",
                leftPerson.getId());
        jdbcTemplate.update("UPDATE shrine.users SET deleted = TRUE WHERE id = ?", leftPerson.getId());
        User livePerson = createUser();
        UUID unknownId = UUID.randomUUID();
        List<UUID> ids = List.of(leftPerson.getId(), livePerson.getId(), unknownId);

        // Act
        Map<UUID, String> historyNames = kayaUserQueryService.getDisplayNamesIncludingDeleted(organization.getId(), ids);
        Map<UUID, String> liveNames = kayaUserQueryService.getDisplayNames(organization.getId(), ids);

        // Assert
        // History names both people, the live one by the sign-in email; the live lookup only the live one.
        assertEquals(Map.of(leftPerson.getId(), "Ada Lovelace", livePerson.getId(), livePerson.getEmail()),
                historyNames);
        assertEquals(Map.of(livePerson.getId(), livePerson.getEmail()), liveNames);
    }
}
