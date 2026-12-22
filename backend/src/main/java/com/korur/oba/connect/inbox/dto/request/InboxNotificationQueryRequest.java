package com.korur.oba.connect.inbox.dto.request;

// 1. Framework-level
import org.springframework.data.domain.Sort;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

// 3. Java SDK

// 4. Internal
import com.korur.oba.connect.inbox.constant.InboxConstant;
import com.korur.oba.connect.inbox.entity.InboxNotification;
import com.korur.oba.dojo.dto.QueryRequest;
import com.korur.oba.shrine.access.enums.App;

/**
 * Purpose:
 * Holds the page and the optional filters of a member's list of notifications.
 *
 * Bigger picture:
 * The filters only narrow what the member may see; the organization and the recipient are never read from
 * this request. The list always shows the newest notification first, so sortBy and sortDirection have no
 * effect.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@Getter
@Setter
@NoArgsConstructor
@Schema(description = "Page and filters of the caller's notifications")
public class InboxNotificationQueryRequest extends QueryRequest {

    // Null means no filter, which is why this is not a primitive: false asks for the read ones only.
    @Schema(description = "True keeps unread notifications, false keeps read ones; without a value both are kept",
            nullable = true, example = "true")
    private Boolean unread;

    @Schema(description = "Keeps the notifications of this app; an app the caller cannot open gives an empty page",
            nullable = true, example = "KAZAN")
    private App app;

    @Override
    protected Class<?> getSortEntityClass() {
        return InboxNotification.class;
    }

    // Newest first, because an inbox is read from the latest event back.
    @Override
    protected Sort defaultSort() {
        return Sort.by(Sort.Direction.DESC, InboxConstant.FIELD_CREATED_AT);
    }

    // The list keeps one fixed order, so no requested field is offered and each one falls back to the default.
    @Override
    protected String toSortProperty(String requestedSortBy) {
        return null;
    }
}
