package com.korur.oba.connect.cloudflare.constant.service;

/**
 * Log message constants for the reads of Cloudflare connections. They name ids and counts, never the team
 * domain or the AUD tag.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class CloudflareConnectionQueryServiceLogConstant {

    private CloudflareConnectionQueryServiceLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String CONNECTIONS_LISTING = "Listing Cloudflare connections";
    public static final String CONNECTIONS_LISTED = "Listed Cloudflare connections: count={}";
    public static final String RESPONSES_BUILDING = "Building Cloudflare connection responses: found={}";
    public static final String RESPONSES_BUILT = "Built Cloudflare connection responses: count={}";
    public static final String ORGANIZATION_FINDING = "Finding the organization of a Cloudflare Access application";
    public static final String ORGANIZATION_FOUND = "Found the organization of a Cloudflare Access application: found={}";
    public static final String PRINCIPAL_BUILDING = "Building the posture caller of a Cloudflare connection: found={}";
    public static final String PRINCIPAL_BUILT = "Built the posture caller of a Cloudflare connection: built={}";
    public static final String TEAM_NAME_FINDING = "Finding the team name of the Cloudflare connection";
    public static final String TEAM_NAME_FOUND = "Found the team name of the Cloudflare connection: found={}";
    public static final String TEAM_NAME_SELECTING = "Selecting the team name of a connection: found={}";
    public static final String TEAM_NAME_SELECTED = "Selected the team name of a connection: selected={}";
}
