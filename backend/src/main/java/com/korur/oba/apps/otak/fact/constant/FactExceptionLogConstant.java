package com.korur.oba.apps.otak.fact.constant;

/**
 * Purpose:
 * Holds the log messages for refused facts, and for a fact that is missing where one must exist.
 *
 * Bigger picture:
 * Logged by the fact validator just before it throws. These messages say why a fact was refused and never hold its key,
 * text or source.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-27
 */
public final class FactExceptionLogConstant {

    private FactExceptionLogConstant() {
    }

    public static final String FACT_OWNER_NOT_ACTIVE_PERSON = "Fact owner refused, no active person of the organization: ownerUserId={}";
    public static final String FACT_END_DATE_PAST = "Fact end date refused, before today in UTC: endDate={}, today={}";
    public static final String FACT_PROPOSAL_OPEN = "Fact proposal refused, the fact already has a proposed version: factId={}";
    public static final String FACT_MISSING = "Fact missing right after its row was created or found";
}
