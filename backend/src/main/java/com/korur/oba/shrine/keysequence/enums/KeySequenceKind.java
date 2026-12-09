package com.korur.oba.shrine.keysequence.enums;

/**
 * Purpose:
 * Names each kind of item that carries a numbered key, with the prefix its keys use until an organization saves
 * its own.
 *
 * Bigger picture:
 * Every kind has its own counter per organization, so a control and a risk created at the same moment never wait for
 * each other. The default prefixes live only here: an organization without a saved row for a kind reads this prefix,
 * and its first number or prefix save creates the row with it. The values match the database enum
 * shrine_key_sequence_kind_enum. The kinds are Kazan's compliance items, vulnerabilities, runbooks and playbooks,
 * but the prefixes are organization data, so the enum lives in shrine and depends on no app.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-09
 */
public enum KeySequenceKind {

    // A compliance control, such as KCTL-23.
    CONTROL("KCTL"),

    // A compliance asset, such as KAST-04.
    ASSET("KAST"),

    // A compliance risk, such as KRSK-07.
    RISK("KRSK"),

    // A piece of compliance evidence, such as KEVD-12.
    EVIDENCE("KEVD"),

    // A compliance policy, such as KPOL-03.
    POLICY("KPOL"),

    // A vulnerability, such as KVE-04.
    VULNERABILITY("KVE"),

    // A runbook, a linear checklist for one technical task, such as KRBK-02.
    RUNBOOK("KRBK"),

    // A playbook, the response to one scenario that combines runbooks, such as KPBK-01.
    PLAYBOOK("KPBK");

    // The prefix of new keys of this kind in an organization that never saved its own.
    private final String defaultPrefix;

    // Fixes the default prefix of a value.
    KeySequenceKind(String defaultPrefix) {
        this.defaultPrefix = defaultPrefix;
    }

    /**
     * Purpose:
     * Returns the prefix that new keys of this kind use until the organization saves its own.
     *
     * Bigger picture:
     * Read when a number is claimed or a prefix is read for an organization without a saved row.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @return the default prefix
     */
    public String getDefaultPrefix() {
        return defaultPrefix;
    }
}
