package com.korur.oba.connect.stalwart.util;

// 2. Third-party
import tools.jackson.databind.JsonNode;

// 3. Java SDK
import java.util.HashMap;
import java.util.Map;

// 4. Internal
import com.korur.oba.connect.stalwart.dto.StalwartUserAccount;

import static com.korur.oba.connect.stalwart.constant.StalwartJmapConstant.*;
import static com.korur.oba.connect.stalwart.constant.StalwartManagementConstant.*;

/**
 * Writes and reads a person's account in the words of Stalwart's management API.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
public final class StalwartAccountUtil {

    private StalwartAccountUtil() {
        throw new UnsupportedOperationException("Utility class should not be instantiated");
    }

    /**
     * Builds a new account that is open. It has no password, so the person signs in with Oba's own login only.
     *
     * @param domainId    the server's id of the domain
     * @param localPart   the part of the address before the @
     * @param displayName the name others see
     * @return the account
     */
    public static Map<String, Object> buildAccount(String domainId, String localPart, String displayName) {
        // The server wants every field, also the empty ones
        Map<String, Object> account = new HashMap<>();
        account.put(FIELD_VARIANT, VARIANT_USER);
        account.put(FIELD_NAME, localPart);
        account.put(FIELD_DOMAIN_ID, domainId);
        account.put(FIELD_DESCRIPTION, displayName);
        account.put(FIELD_CREDENTIALS, Map.of());
        account.put(FIELD_ALIASES, Map.of());
        account.put(FIELD_MEMBER_GROUP_IDS, Map.of());
        account.put(FIELD_ROLES, Map.of(FIELD_VARIANT, VARIANT_USER));
        account.put(FIELD_PERMISSIONS, buildPermissions(false));
        account.put(FIELD_QUOTAS, Map.of());
        account.put(FIELD_ENCRYPTION_AT_REST, Map.of(FIELD_VARIANT, VARIANT_DISABLED));
        return account;
    }

    /**
     * Builds the change that blocks an account or opens it.
     *
     * @param account   the account as it is
     * @param isBlocked whether to block it
     * @return the change, which leaves alone whatever else an administrator set for this account
     */
    public static Map<String, Object> buildAccessPatch(StalwartUserAccount account, boolean isBlocked) {
        // For an account with the permissions of its role, which has none of its own that could be lost
        Map<String, Object> whole = Map.of(FIELD_PERMISSIONS, buildPermissions(isBlocked));
        // For any other account
        Map<String, Object> each = buildEachPermission(isBlocked);
        // The one that fits this account
        return selectPatch(account, whole, each);
    }

    /**
     * Tells whether an account is shut.
     *
     * @param permissions the permissions of the account
     * @return whether one of those that open an account is missing or denied
     */
    public static boolean isBlocked(JsonNode permissions) {
        // It takes all of them to use the mail
        return isAnyMissing(permissions);
    }

    private static Map<String, Object> selectPatch(StalwartUserAccount account, Map<String, Object> whole,
                                                   Map<String, Object> each) {
        // Replacing the whole would throw away what an administrator set
        if (account.hasOwnPermissions()) {
            return each;
        }
        return whole;
    }

    private static Map<String, Object> buildEachPermission(boolean isBlocked) {
        String given = FIELD_ENABLED_PERMISSIONS;
        String taken = FIELD_DISABLED_PERMISSIONS;
        // The two lists change places
        if (isBlocked) {
            given = FIELD_DISABLED_PERMISSIONS;
            taken = FIELD_ENABLED_PERMISSIONS;
        }
        Map<String, Object> patch = new HashMap<>();
        // Each permission by its own path, and null takes one out
        for (String permission : OPENING_PERMISSIONS) {
            patch.put(FIELD_PERMISSIONS + "/" + given + "/" + permission, true);
            patch.put(FIELD_PERMISSIONS + "/" + taken + "/" + permission, null);
        }
        return patch;
    }

    private static boolean isAnyMissing(JsonNode permissions) {
        // Without only one of them the person cannot use their mail
        for (String permission : OPENING_PERMISSIONS) {
            if (!permissions.path(FIELD_ENABLED_PERMISSIONS).path(permission).asBoolean(false)
                    || permissions.path(FIELD_DISABLED_PERMISSIONS).path(permission).asBoolean(false)) {
                return true;
            }
        }
        return false;
    }

    private static Map<String, Object> buildPermissions(boolean isBlocked) {
        Map<String, Boolean> opening = new HashMap<>();
        // The role of a person has none of these
        for (String permission : OPENING_PERMISSIONS) {
            opening.put(permission, true);
        }
        // A blocked account is also denied them outright, whatever its role gives
        if (isBlocked) {
            return Map.of(FIELD_VARIANT, VARIANT_MERGE, FIELD_ENABLED_PERMISSIONS, Map.of(),
                    FIELD_DISABLED_PERMISSIONS, opening);
        }
        return Map.of(FIELD_VARIANT, VARIANT_MERGE, FIELD_ENABLED_PERMISSIONS, opening,
                FIELD_DISABLED_PERMISSIONS, Map.of());
    }
}
