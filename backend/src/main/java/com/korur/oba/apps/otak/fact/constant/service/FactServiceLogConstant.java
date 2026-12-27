package com.korur.oba.apps.otak.fact.constant.service;

/**
 * Log messages for fact service operations. They never hold the key, text or source of a fact.
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-27
 */
public final class FactServiceLogConstant {

    private FactServiceLogConstant() {
    }

    public static final String PROPOSING_FACT = "Proposing fact: ownerUserId={}, endDate={}";
    public static final String FACT_PROPOSED = "Fact proposed: factId={}, versionId={}, versionNumber={}";
    public static final String FACT_PROPOSAL_COMPLETED = "Fact proposal completed: factId={}";
}
