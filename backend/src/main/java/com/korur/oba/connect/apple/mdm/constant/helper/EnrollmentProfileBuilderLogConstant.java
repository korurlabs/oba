package com.korur.oba.connect.apple.mdm.constant.helper;

/**
 * Log messages of the enrollment profile builder. They name the connection, never a key, the push topic
 * or the enrollment's client identifier.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class EnrollmentProfileBuilderLogConstant {

    private EnrollmentProfileBuilderLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String BUILDING_PROFILE = "Building the enrollment profile of Apple connection {}";
    public static final String PROFILE_BUILT = "Built the enrollment profile of Apple connection {}: {} signed bytes";
    public static final String BUILDING_ACME_PAYLOAD = "Building the ACME payload of Apple connection {}";
    public static final String ACME_PAYLOAD_BUILT = "Built the ACME payload of Apple connection {}";
    public static final String BUILDING_MDM_PAYLOAD = "Building the MDM payload of Apple connection {}";
    public static final String MDM_PAYLOAD_BUILT = "Built the MDM payload of Apple connection {}";
    public static final String BUILDING_PROFILE_PLIST = "Building the profile plist of Apple connection {}";
    public static final String PROFILE_PLIST_BUILT = "Built the profile plist of Apple connection {}";
    public static final String SIGNING_PROFILE = "Signing the enrollment profile of Apple connection {}";
    public static final String PROFILE_SIGNED = "Signed the enrollment profile of Apple connection {}";
    public static final String PROFILE_SIGNING_FAILED = "Signing the enrollment profile of Apple connection {} failed";
}
