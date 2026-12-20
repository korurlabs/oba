package com.korur.oba.shrine.device.dto.request;

// 1. Framework-level
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

// 3. Java SDK
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.annotation.NullOrNotBlank;
import com.korur.oba.dojo.dto.QueryRequest;
import com.korur.oba.shrine.device.constant.DeviceConstant;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.enums.DeviceStatus;

/**
 * Purpose:
 * Holds the paging, filters and sort of the list of an organization's managed Macs.
 *
 * Bigger picture:
 * Paged through {@link QueryRequest}: page starts at 1 and amount is 1 to 50, 25 when absent. sortBy takes
 * serialNumber, name, model, osVersion, status, lastCheckInAt or createdAt; any other value, or none, sorts by
 * serial number. Every filter is optional and the filters are ANDed.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Schema(description = "Paging, filters and sort of the device list")
@Getter
@Setter
@NoArgsConstructor
public class DeviceQueryRequest extends QueryRequest {

    /** The fields a client may sort by. */
    private static final Set<String> SORTABLE_FIELDS = Set.of(DeviceConstant.FIELD_SERIAL_NUMBER,
            DeviceConstant.FIELD_NAME, DeviceConstant.FIELD_MODEL, DeviceConstant.FIELD_OS_VERSION,
            DeviceConstant.FIELD_STATUS, DeviceConstant.FIELD_LAST_CHECK_IN_AT, DeviceConstant.FIELD_CREATED_AT);

    @Schema(description = "Matches the serial number or the name, partial and case ignored", nullable = true,
            example = "C02X")
    @NullOrNotBlank(message = DeviceConstant.SEARCH_BLANK_MESSAGE)
    @Size(max = DeviceConstant.SEARCH_MAX_LENGTH, message = DeviceConstant.SEARCH_SIZE_MESSAGE)
    private String search;

    @Schema(description = "Filter by owner user id, exact", nullable = true,
            example = "1b2c3d4e-5f6a-4b7c-8d9e-0f1a2b3c4d5e")
    private UUID ownerUserId;

    @Schema(description = "Filter by the macOS version the Mac reports, exact", nullable = true,
            example = "15.2")
    @NullOrNotBlank(message = DeviceConstant.OS_VERSION_BLANK_MESSAGE)
    @Size(max = DeviceConstant.OS_VERSION_MAX_LENGTH, message = DeviceConstant.OS_VERSION_SIZE_MESSAGE)
    private String osVersion;

    @Schema(description = "Filter by status", nullable = true, example = "ENROLLED")
    private DeviceStatus status;

    /**
     * Keeps the Macs whose last check-in is at or after this instant. Null means no lower bound; a Mac that
     * never checked in is left out when a bound is given.
     */
    @Schema(description = "Keep Macs last checked in at or after this ISO-8601 instant", nullable = true,
            example = "2026-12-01T00:00:00Z")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
    private Instant lastCheckInFrom;

    @Schema(description = "Keep Macs last checked in before this ISO-8601 instant", nullable = true,
            example = "2026-12-15T00:00:00Z")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
    private Instant lastCheckInTo;

    @Override
    protected Class<?> getSortEntityClass() {
        return Device.class;
    }

    /**
     * By serial number, the name Apple Business Manager and the Mac both know.
     */
    @Override
    protected Sort defaultSort() {
        return Sort.by(Sort.Direction.ASC, DeviceConstant.FIELD_SERIAL_NUMBER);
    }

    /**
     * Only the offered fields sort, so a sortBy cannot reach an attribute the list does not offer, such as
     * the organization or the reported owner email.
     */
    @Override
    protected String toSortProperty(String requestedSortBy) {
        // A field the list does not offer sorts by the default.
        if (!SORTABLE_FIELDS.contains(requestedSortBy)) {
            return null;
        }
        return requestedSortBy;
    }
}
