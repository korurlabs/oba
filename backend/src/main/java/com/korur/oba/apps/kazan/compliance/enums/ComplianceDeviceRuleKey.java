package com.korur.oba.apps.kazan.compliance.enums;

/**
 * Purpose:
 * Names each rule a Mac that Ulak manages is checked against, and the control category its result is evidence for.
 *
 * Bigger picture:
 * The key is stable: it names a rule in a posture result and in the incident key of a failed rule, so a Mac failing
 * the same rule again finds the same open ticket. Every rule evidences the controls of
 * {@link ComplianceControlCategory#DEVICES}, the layer of the staff's laptops, so the result of a check lands on the
 * controls that state the device policy, not on one control picked by hand.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-24
 */
public enum ComplianceDeviceRuleKey {

    // FileVault encrypts the disk, so a lost Mac gives away no data. Reads FDE_Enabled of the SecurityInfo inventory.
    FILEVAULT(ComplianceControlCategory.DEVICES),

    // The recovery key of an encrypted disk is escrowed in Ulak, so the organization can unlock the Mac. A Mac
    // encrypted before enrollment has none until it is encrypted again or its user escrows a new key. Reads
    // FDE_Enabled of the SecurityInfo inventory and whether Ulak holds the Mac's current key.
    FILEVAULT_KEY_ESCROW(ComplianceControlCategory.DEVICES),

    // The application firewall is on, so no unknown service takes connections. Reads FirewallSettings.FirewallEnabled
    // of the SecurityInfo inventory.
    FIREWALL(ComplianceControlCategory.DEVICES),

    // macOS runs the latest security release of its major version, or the oldest release it misses is still inside
    // the baseline's update window. Reads the device's macOS version and Apple's security releases.
    OS_UPDATE(ComplianceControlCategory.DEVICES),

    // macOS is not below the baseline's minimum version, so a Mac on a major version Apple no longer patches fails
    // even when no release of its major version is known. Reads the device's macOS version.
    OS_MINIMUM(ComplianceControlCategory.DEVICES),

    // System Integrity Protection is on, so no process can change the protected system files. Reads
    // SystemIntegrityProtectionEnabled of the SecurityInfo inventory.
    SIP(ComplianceControlCategory.DEVICES),

    // Gatekeeper is on, so the Mac opens only signed and notarized apps. Reads the Gatekeeper state of the
    // SecurityInfo inventory.
    GATEKEEPER(ComplianceControlCategory.DEVICES),

    // The Mac checked in within the last seven days, so its other results describe its current state. Reads the
    // device's last check-in time.
    CHECK_IN(ComplianceControlCategory.DEVICES),

    // Every profile of the device baseline is installed, so the Mac enforces what the organization set. Reads the
    // Mac's ProfileList answer.
    BASELINE_PROFILES(ComplianceControlCategory.DEVICES),

    // macOS is at least every security release of its major version that fixes a published CVE, so the Mac carries
    // no vulnerability Apple already fixed. Reads the device's macOS version and the CVEs each release fixes.
    MACOS_VULNERABILITIES(ComplianceControlCategory.DEVICES),

    // No app the CVE feed covers runs a version that a published CVE affects, so the Mac carries no known
    // vulnerability of its browsers and tools. Reads the Mac's InstalledApplicationList answer and NVD's CVEs.
    APP_VULNERABILITIES(ComplianceControlCategory.DEVICES);

    private final ComplianceControlCategory controlCategory;

    /**
     * Purpose:
     * Binds the rule to the control category its result is evidence for.
     *
     * Bigger picture:
     * Fixed in code, so no organization can move a device check onto a control it does not belong to.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param controlCategory the category of the controls the rule evidences
     */
    ComplianceDeviceRuleKey(ComplianceControlCategory controlCategory) {
        this.controlCategory = controlCategory;
    }

    /**
     * Purpose:
     * Gives the category of the controls the rule's result is evidence for.
     *
     * Bigger picture:
     * The organization's controls of this category receive the result of every check of the rule.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @return the control category
     */
    public ComplianceControlCategory getControlCategory() {
        return controlCategory;
    }
}
