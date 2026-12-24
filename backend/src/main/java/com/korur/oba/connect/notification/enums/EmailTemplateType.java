package com.korur.oba.connect.notification.enums;

/**
 * Email template types for Sensey notifications.
 */
public enum EmailTemplateType {

    // Onboarding
    WELCOME_EMAIL("welcome-email"),

    // Organization Invitations (App-driven, not Keycloak)
    ORGANIZATION_INVITATION_EXISTING_USER("organization-invitation-existing-user"),
    ORGANIZATION_INVITATION_NEW_USER("organization-invitation-new-user"),
    ORGANIZATION_INVITATION_ACCEPTED("organization-invitation-accepted"),
    ORGANIZATION_MEMBER_REMOVED("organization-member-removed"),
    ORGANIZATION_ROLE_CHANGED("organization-role-changed"),

    // Passchat
    PASSCHAT_SECRET_SHARED("passchat-secret-shared"),
    PASSCHAT_SECRET_EXPIRED("passchat-secret-expired"),
    PASSCHAT_STORAGE_ACK_REQUIRED("passchat-storage-ack-required"),

    // Security & Alerts (app-side only)
    UNUSUAL_ACTIVITY_DETECTED("unusual-activity-detected"),
    DATA_EXPORT_READY("data-export-ready"),
    ACCOUNT_STATUS_CHANGED("account-status-changed"),

    // Ulak devices
    DEVICE_FILEVAULT_KEY_REVEALED("device-filevault-key-revealed"),
    DEVICE_LOCK_REQUESTED("device-lock-requested"),
    DEVICE_ERASE_REQUESTED("device-erase-requested"),
    DEVICE_RETIRE_REQUESTED("device-retire-requested"),
    DEVICE_BASELINE_CHANGED("device-baseline-changed"),
    APPLE_CREDENTIAL_ENDING("apple-credential-ending"),

    // Kazan tickets
    TICKET_EXPIRATION_REMINDER("ticket-expiration-reminder"),

    // System
    SYSTEM_NOTIFICATION("system-notification");

    private final String templateName;

    EmailTemplateType(String templateName) {
        this.templateName = templateName;
    }

    public String getTemplateName() {
        return templateName;
    }
}
