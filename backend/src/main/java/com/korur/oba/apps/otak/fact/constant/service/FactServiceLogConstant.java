package com.korur.oba.apps.otak.fact.constant.service;

/**
 * Purpose:
 * Holds the log messages for fact service operations, which follow a proposal, a decision or a read from its start to its end.
 *
 * Bigger picture:
 * These messages never hold the key, text or source of a fact. They identify a stored fact and its versions by id.
 * The read of one fact starts with only a key, so its start message names no fact. The list of facts logs its page and
 * counts, not the id of each fact.
 *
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

    public static final String APPROVING_FACT_VERSION = "Approving fact version: versionId={}";
    public static final String FACT_VERSION_APPROVED = "Fact version approved: factId={}, versionId={}, versionNumber={}";
    public static final String FACT_VERSION_APPROVAL_COMPLETED = "Fact version approval completed: versionId={}";

    public static final String RETIRING_EARLIER_APPROVED_VERSION = "Retiring earlier approved fact version: factId={}";
    public static final String EARLIER_APPROVED_VERSION_RETIRED = "Earlier approved fact version retired: factId={}, versionId={}";
    public static final String NO_EARLIER_APPROVED_VERSION = "No earlier approved fact version to retire: factId={}";

    public static final String RETIRING_FACT_VERSION = "Retiring fact version: versionId={}";
    public static final String FACT_VERSION_RETIRED = "Fact version retired: factId={}, versionId={}, previousStatus={}";
    public static final String FACT_VERSION_RETIREMENT_COMPLETED = "Fact version retirement completed: versionId={}";

    public static final String READING_VALID_FACT = "Reading valid fact";
    public static final String VALID_FACT_READ = "Valid fact read: factId={}, versionId={}, versionNumber={}";

    public static final String READING_VALID_PUBLIC_FACT = "Reading valid public fact";
    public static final String VALID_PUBLIC_FACT_READ = "Valid public fact read: factId={}, versionId={}, versionNumber={}";

    public static final String LISTING_FACTS = "Listing facts: page={}, amount={}";
    public static final String FACTS_LISTED = "Facts listed: factCount={}, totalFactCount={}";
    public static final String READING_VERSIONS_OF_FACTS = "Reading versions of facts: factCount={}";
    public static final String VERSIONS_OF_FACTS_READ = "Versions of facts read: factCount={}, versionCount={}";
    public static final String BUILDING_FACT_LIST = "Building fact list: factCount={}";
    public static final String FACT_LIST_BUILT = "Fact list built: factCount={}";
}
