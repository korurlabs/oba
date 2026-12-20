package com.korur.oba.shrine.device.specification;

// 1. Framework-level
import org.springframework.data.jpa.domain.Specification;

// 3. Java SDK
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.constant.DeviceConstant;
import com.korur.oba.shrine.device.dto.request.DeviceQueryRequest;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.enums.DeviceStatus;

/**
 * Purpose:
 * Builds the JPA Specifications of the list of an organization's managed Macs.
 *
 * Bigger picture:
 * The optional filters return noOp() for a null value, so they chain with AND. The organization filter has
 * no no-op: it separates tenants, so a missing id matches nothing. Soft-deleted devices are left out by the
 * entity's soft delete mapping.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
public final class DeviceSpecification {

    private DeviceSpecification() {
        throw new UnsupportedOperationException("Utility class");
    }

    /**
     * Returns a no-op specification that matches all records.
     */
    private static Specification<Device> noOp() {
        return (root, query, cb) -> cb.conjunction();
    }

    /**
     * Keeps the devices of the organization; never a no-op, so another tenant's Macs never show.
     */
    public static Specification<Device> belongsToOrganization(UUID organizationId) {
        return (root, query, cb) -> cb.equal(root.get(DeviceConstant.FIELD_ORGANIZATION_ID), organizationId);
    }

    /**
     * Matches the serial number or the name, case ignored. The wildcards of LIKE are escaped, so a search
     * for "a_b" matches only that text.
     */
    public static Specification<Device> searchSpecification(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return noOp();
        }
        String escaped = keyword.strip().toLowerCase(Locale.ROOT)
                .replaceAll(DeviceConstant.LIKE_SPECIAL_CHARACTERS_PATTERN, DeviceConstant.LIKE_ESCAPED_REPLACEMENT);
        String pattern = DeviceConstant.LIKE_WILDCARD + escaped + DeviceConstant.LIKE_WILDCARD;
        return (root, query, cb) -> cb.or(
                cb.like(cb.lower(root.get(DeviceConstant.FIELD_SERIAL_NUMBER)), pattern, DeviceConstant.LIKE_ESCAPE),
                cb.like(cb.lower(root.get(DeviceConstant.FIELD_NAME)), pattern, DeviceConstant.LIKE_ESCAPE));
    }

    /**
     * Keeps the Macs the person owns. Returns no-op if ownerUserId is null.
     */
    public static Specification<Device> byOwner(UUID ownerUserId) {
        if (ownerUserId == null) {
            return noOp();
        }
        return (root, query, cb) -> cb.equal(root.get(DeviceConstant.FIELD_OWNER_USER_ID), ownerUserId);
    }

    /**
     * Keeps the Macs on the macOS version, compared after trimming. Returns no-op if osVersion is null or
     * blank.
     */
    public static Specification<Device> byOsVersion(String osVersion) {
        if (osVersion == null || osVersion.isBlank()) {
            return noOp();
        }
        String version = osVersion.strip();
        return (root, query, cb) -> cb.equal(root.get(DeviceConstant.FIELD_OS_VERSION), version);
    }

    /**
     * Keeps the Macs in the status. Returns no-op if status is null.
     */
    public static Specification<Device> byStatus(DeviceStatus status) {
        if (status == null) {
            return noOp();
        }
        return (root, query, cb) -> cb.equal(root.get(DeviceConstant.FIELD_STATUS), status);
    }

    /**
     * Keeps the Macs last checked in at or after the instant. Returns no-op if from is null.
     */
    public static Specification<Device> byLastCheckInFrom(Instant from) {
        if (from == null) {
            return noOp();
        }
        return (root, query, cb) -> cb.greaterThanOrEqualTo(root.get(DeviceConstant.FIELD_LAST_CHECK_IN_AT), from);
    }

    /**
     * Keeps the Macs last checked in before the instant. Returns no-op if to is null.
     */
    public static Specification<Device> byLastCheckInTo(Instant to) {
        if (to == null) {
            return noOp();
        }
        return (root, query, cb) -> cb.lessThan(root.get(DeviceConstant.FIELD_LAST_CHECK_IN_AT), to);
    }

    /**
     * Builds the specification of the device list: one organization and every filter the request holds.
     *
     * @param organizationId the organization whose Macs are listed
     * @param request        the list filters
     * @return combined specification with all applicable filters
     */
    public static Specification<Device> filterBy(UUID organizationId, DeviceQueryRequest request) {
        return belongsToOrganization(organizationId)
                .and(searchSpecification(request.getSearch()))
                .and(byOwner(request.getOwnerUserId()))
                .and(byOsVersion(request.getOsVersion()))
                .and(byStatus(request.getStatus()))
                .and(byLastCheckInFrom(request.getLastCheckInFrom()))
                .and(byLastCheckInTo(request.getLastCheckInTo()));
    }
}
