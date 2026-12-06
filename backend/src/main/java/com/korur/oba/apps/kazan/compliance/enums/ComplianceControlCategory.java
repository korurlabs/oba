package com.korur.oba.apps.kazan.compliance.enums;

/**
 * Purpose:
 * Names the layer of the organization's IT a control belongs to, after the ten
 * layers of a cyberscan from the top of the stack down.
 *
 * Bigger picture:
 * The score is broken down per category, so the clients can show which layer is
 * weakest. The declaration order is the display order. Mapped to the PostgreSQL
 * enum kazan_compliance_control_category_enum, whose values must stay in the same
 * order.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-11-25
 * @updated 2026-12-06
 */
public enum ComplianceControlCategory {

    // Accounts, sign-in and access rights of people and services.
    IDENTITY,

    // Office tools such as mail, calendars and shared documents.
    OFFICE,

    // The network and its edge: firewalls, VPN, DNS and anything reachable from the internet.
    NETWORK_EDGE,

    // The cloud accounts and subscriptions the organization runs its systems in.
    CLOUD_PLATFORM,

    // The applications the organization builds or uses.
    APPLICATIONS,

    // The organization's data: where it lives, who can read it and how it is backed up.
    DATA,

    // Laptops, phones and other devices of the staff.
    DEVICES,

    // How software is built and shipped, and the outside code and suppliers it depends on.
    DEVELOPMENT_SUPPLY_CHAIN,

    // Spotting an attack and acting on it: logging, alerts and incident handling.
    DETECTION_RESPONSE,

    // Policies, records and other paperwork that standards and laws ask for.
    COMPLIANCE
}
