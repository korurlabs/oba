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
import com.korur.oba.shrine.device.entity.DeviceCommand;

/**
 * Paging and sort of a Mac's command history: page starts at 1 and amount is 1 to 50, 25 when absent. sortBy
 * takes createdAt, sentAt, completedAt, status or requestType; any other value, or none, shows the newest
 * command first.
 */
@Schema(description = "Paging and sort of a device's command history")
@Getter
@Setter
@NoArgsConstructor
public class DeviceCommandQueryRequest extends QueryRequest {

    private static final Set<String> SORTABLE_FIELDS = Set.of(DeviceConstant.FIELD_CREATED_AT,
            DeviceConstant.FIELD_SENT_AT, DeviceConstant.FIELD_COMPLETED_AT, DeviceConstant.FIELD_STATUS,
            DeviceConstant.FIELD_REQUEST_TYPE);

    @Override
    protected Class<?> getSortEntityClass() {
        return DeviceCommand.class;
    }

    // Newest first, because an admin opens the history to see what just happened to the Mac.
    @Override
    protected Sort defaultSort() {
        return Sort.by(Sort.Direction.DESC, DeviceConstant.FIELD_CREATED_AT);
    }

    // Only the offered fields sort, so a sortBy cannot reach the payload, the result or the ErrorChain.
    @Override
    protected String toSortProperty(String requestedSortBy) {
        if (!SORTABLE_FIELDS.contains(requestedSortBy)) {
            return null;
        }
        return requestedSortBy;
    }
}
