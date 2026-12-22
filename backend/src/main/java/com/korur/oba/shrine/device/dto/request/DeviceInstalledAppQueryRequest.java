package com.korur.oba.shrine.device.dto.request;

// 1. Framework-level
import org.springframework.data.domain.Sort;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

// 3. Java SDK
import java.util.Set;

// 4. Internal
import com.korur.oba.dojo.dto.QueryRequest;
import com.korur.oba.shrine.device.constant.DeviceConstant;
import com.korur.oba.shrine.device.entity.DeviceInstalledApp;

/**
 * Paging and sort of the apps a Mac listed: page starts at 1 and amount is 1 to 50, 25 when absent. sortBy
 * takes name, bundleId or version; any other value, or none, sorts by name.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-22
 */
@Schema(description = "Paging and sort of a device's installed apps")
@Getter
@Setter
@NoArgsConstructor
public class DeviceInstalledAppQueryRequest extends QueryRequest {

    private static final Set<String> SORTABLE_FIELDS = Set.of(DeviceConstant.FIELD_NAME,
            DeviceConstant.FIELD_BUNDLE_ID, DeviceConstant.FIELD_VERSION);

    @Override
    protected Class<?> getSortEntityClass() {
        return DeviceInstalledApp.class;
    }

    // By name, because an admin looks an app up the way the Mac's Applications folder lists it.
    // The inherited tie-break on id keeps apps of the same name in one order across pages.
    @Override
    protected Sort defaultSort() {
        return Sort.by(Sort.Direction.ASC, DeviceConstant.FIELD_NAME);
    }

    // Only the offered fields sort, so a sortBy cannot reach the organization or device columns.
    @Override
    protected String toSortProperty(String requestedSortBy) {
        if (!SORTABLE_FIELDS.contains(requestedSortBy)) {
            return null;
        }
        return requestedSortBy;
    }
}
