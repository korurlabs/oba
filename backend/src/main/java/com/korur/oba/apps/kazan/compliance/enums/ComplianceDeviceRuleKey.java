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
 * @updated 2026-12-21
 */
public enum ComplianceDeviceRuleKey {

    // FileVault encrypts the disk, so a lost Mac gives away no data. Reads FDE_Enabled of the SecurityInfo inventory.
    FILEVAULT(ComplianceControlCategory.DEVICES),

    // The application firewall is on, so no unknown service takes connections. Reads FirewallSettings.FirewallEnabled
    // of the SecurityInfo inventory.
    FIREWALL(ComplianceControlCategory.DEVICES),

    // macOS runs the latest security release of its major version, or the oldest release it misses is still inside
    // the baseline's update window. Reads the device's macOS version and Apple's security releases.
    OS_UPDATE(ComplianceControlCategory.DEVICES),

    // Every profile of the device baseline is installed, so the Mac enforces what the organization set. Reads the
    // Mac's ProfileList answer.
    BASELINE_PROFILES(ComplianceControlCategory.DEVICES);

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
