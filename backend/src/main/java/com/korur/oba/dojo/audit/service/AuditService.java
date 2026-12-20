package com.korur.oba.dojo.audit.service;

// 4. Internal
import com.korur.oba.dojo.audit.dto.request.AuditLogRequest;

/**
 * Shared audit service for logging lifecycle actions across domains.
 * Used for tracking user disable/delete, member removal, organization deletion, etc.
 */
public interface AuditService {

    /**
     * Logs an audit event for a lifecycle action.
     *
     * @param request the audit log request containing all event details
     */
    void log(AuditLogRequest request);

    /**
     * Logs an audit event in the caller's transaction, so the row is written exactly when the change it
     * records commits, and a refused or rolled-back change leaves no row. Needs no second pooled
     * connection, unlike {@link #log}.
     *
     * @param request the audit log request containing all event details
     * @throws org.springframework.transaction.IllegalTransactionStateException when called outside a
     *         transaction
     */
    void logInCurrentTransaction(AuditLogRequest request);
}
