package com.korur.oba.apps.kazan.ticket.support;

// 3. Java SDK
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.ticket.dto.request.TicketDrillRequest;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketExpirationRequest;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketUpdateRequest;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.entity.TicketAssignee;
import com.korur.oba.apps.kazan.ticket.entity.TicketLabel;
import com.korur.oba.apps.kazan.ticket.entity.TicketReviewer;
import com.korur.oba.apps.kazan.ticket.enums.MissionRank;
import com.korur.oba.apps.kazan.ticket.enums.TicketPriority;
import com.korur.oba.apps.kazan.ticket.enums.TicketStatus;
import com.korur.oba.apps.kazan.ticket.enums.TicketType;

/**
 * Builds the full-replacement TicketUpdateRequest a client sends back after reading a ticket: every field starts as
 * the stored ticket holds it, so a test names only the fields its update changes.
 */
public final class TicketUpdateRequestBuilder {

    private String title;
    private String description;
    private TicketType type;
    private TicketStatus status;
    private TicketPriority priority;
    private UUID projectId;
    private UUID milestoneId;
    private UUID controlId;
    private UUID vulnerabilityId;
    private UUID playbookId;
    private UUID parentTicketId;
    private Integer percentage;
    private Integer weight;
    private MissionRank missionRank = MissionRank.M;
    private String rca;
    private String lessonsLearned;
    private Instant dueDate;
    private List<UUID> assigneeIds = new ArrayList<>();
    private List<UUID> reviewerIds = new ArrayList<>();
    private List<UUID> labelIds = new ArrayList<>();
    private TicketDrillRequest drill;
    private TicketExpirationRequest expiration;
    private long version;

    private TicketUpdateRequestBuilder() {
    }

    /**
     * A request that resends the ticket exactly as stored.
     */
    public static TicketUpdateRequestBuilder resending(Ticket ticket) {
        TicketUpdateRequestBuilder builder = new TicketUpdateRequestBuilder();
        builder.title = ticket.getTitle();
        builder.description = ticket.getDescription();
        builder.type = ticket.getType();
        builder.status = ticket.getStatus();
        builder.priority = ticket.getPriority();
        builder.controlId = ticket.getControlId();
        builder.vulnerabilityId = ticket.getVulnerabilityId();
        builder.percentage = ticket.getPercentage();
        builder.weight = ticket.getWeight();
        if (ticket.getMissionRank() != null) {
            builder.missionRank = ticket.getMissionRank();
        }
        builder.dueDate = ticket.getDueDate();
        if (ticket.getProject() != null) {
            builder.projectId = ticket.getProject().getId();
        }
        if (ticket.getMilestone() != null) {
            builder.milestoneId = ticket.getMilestone().getId();
        }
        if (ticket.getParentTicket() != null) {
            builder.parentTicketId = ticket.getParentTicket().getId();
        }
        if (ticket.getIncident() != null) {
            builder.playbookId = ticket.getIncident().getPlaybookId();
            builder.rca = ticket.getIncident().getRca();
            builder.lessonsLearned = ticket.getIncident().getLessonsLearned();
        }
        for (TicketAssignee assignee : ticket.getAssignees()) {
            builder.assigneeIds.add(assignee.getUser().getId());
        }
        for (TicketReviewer reviewer : ticket.getReviewers()) {
            builder.reviewerIds.add(reviewer.getUser().getId());
        }
        for (TicketLabel ticketLabel : ticket.getTicketLabels()) {
            builder.labelIds.add(ticketLabel.getLabel().getId());
        }
        builder.version = ticket.getVersion();
        return builder;
    }

    public TicketUpdateRequestBuilder title(String title) {
        this.title = title;
        return this;
    }

    public TicketUpdateRequestBuilder description(String description) {
        this.description = description;
        return this;
    }

    public TicketUpdateRequestBuilder type(TicketType type) {
        this.type = type;
        return this;
    }

    public TicketUpdateRequestBuilder status(TicketStatus status) {
        this.status = status;
        return this;
    }

    public TicketUpdateRequestBuilder priority(TicketPriority priority) {
        this.priority = priority;
        return this;
    }

    public TicketUpdateRequestBuilder projectId(UUID projectId) {
        this.projectId = projectId;
        return this;
    }

    public TicketUpdateRequestBuilder milestoneId(UUID milestoneId) {
        this.milestoneId = milestoneId;
        return this;
    }

    public TicketUpdateRequestBuilder controlId(UUID controlId) {
        this.controlId = controlId;
        return this;
    }

    public TicketUpdateRequestBuilder vulnerabilityId(UUID vulnerabilityId) {
        this.vulnerabilityId = vulnerabilityId;
        return this;
    }

    public TicketUpdateRequestBuilder playbookId(UUID playbookId) {
        this.playbookId = playbookId;
        return this;
    }

    public TicketUpdateRequestBuilder parentTicketId(UUID parentTicketId) {
        this.parentTicketId = parentTicketId;
        return this;
    }

    public TicketUpdateRequestBuilder percentage(Integer percentage) {
        this.percentage = percentage;
        return this;
    }

    public TicketUpdateRequestBuilder rca(String rca) {
        this.rca = rca;
        return this;
    }

    public TicketUpdateRequestBuilder lessonsLearned(String lessonsLearned) {
        this.lessonsLearned = lessonsLearned;
        return this;
    }

    public TicketUpdateRequestBuilder assigneeIds(List<UUID> assigneeIds) {
        this.assigneeIds = assigneeIds;
        return this;
    }

    public TicketUpdateRequestBuilder reviewerIds(List<UUID> reviewerIds) {
        this.reviewerIds = reviewerIds;
        return this;
    }

    public TicketUpdateRequestBuilder labelIds(List<UUID> labelIds) {
        this.labelIds = labelIds;
        return this;
    }

    public TicketUpdateRequestBuilder drill(TicketDrillRequest drill) {
        this.drill = drill;
        return this;
    }

    public TicketUpdateRequestBuilder expiration(TicketExpirationRequest expiration) {
        this.expiration = expiration;
        return this;
    }

    public TicketUpdateRequestBuilder version(long version) {
        this.version = version;
        return this;
    }

    public TicketUpdateRequest build() {
        return new TicketUpdateRequest(title, description, type, status, priority, projectId, milestoneId,
                controlId, vulnerabilityId, playbookId, parentTicketId, percentage, weight, missionRank, rca,
                lessonsLearned, dueDate, assigneeIds, reviewerIds, labelIds, drill, expiration, version);
    }
}
