package com.korur.oba.shrine.organization.enums;

/**
 * A position a person holds in an organization, from a fixed list, so every organization names the same position
 * the same way and a rule can depend on one.
 *
 * A member may hold several positions at once. Kazan shows them next to the owner of a compliance risk, and
 * ISO/IEC 27001 9.2 asks that internal auditors are objective and impartial, so a member who holds
 * {@link #INTERNAL_AUDITOR} neither owns a risk nor approves its treatment. The declaration order is the order a
 * response lists the positions in. JPA and the PostgreSQL enum map the constants by name.
 */
public enum OrganizationMemberPosition {

    // Chief executive officer.
    CEO,

    // Chief technology officer.
    CTO,

    // Chief operating officer.
    COO,

    // Chief financial officer.
    CFO,

    // Chief information security officer.
    CISO,

    // Data protection officer.
    DPO,

    // Audits the management system; may not own or approve the risks the audit covers.
    INTERNAL_AUDITOR,

    // Leads an engineering team.
    ENGINEERING_MANAGER,

    // Builds software.
    SOFTWARE_ENGINEER,

    // Builds and runs the delivery pipelines and infrastructure.
    DEVOPS_ENGINEER,

    // Secures systems and responds to security events.
    SECURITY_ENGINEER,

    // Owns a product and its roadmap.
    PRODUCT_MANAGER,

    // Designs products and their interfaces.
    DESIGNER,

    // Leads sales.
    SALES_MANAGER,

    // Leads human resources.
    HR_MANAGER,

    // Runs the office.
    OFFICE_MANAGER,

    // Advises the organization from outside its staff.
    CONSULTANT
}
