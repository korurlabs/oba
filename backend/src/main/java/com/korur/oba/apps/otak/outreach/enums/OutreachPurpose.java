package com.korur.oba.apps.otak.outreach.enums;

/**
 * Why an outreach was made, so the test mails sent while building outreach can be told apart
 * from real reach-outs and filtered out of the lists. Mapped by name to the PostgreSQL enum
 * otak_outreach_purpose_enum, in its order. Set on create and changed only by marking the
 * outreach, which is allowed in every status because it labels the outreach and is not part
 * of what the contact received.
 */
public enum OutreachPurpose {

    /**
     * Reached a relation for business; the default of every outreach.
     */
    REAL,

    /**
     * Sent to try a template, a signature or the send path; no business contact.
     */
    TEST
}
