package com.korur.oba.apps.otak.fact.enums;

/**
 * Purpose:
 * States who may be told a version of a fact. Mapped by name to otak_fact_visibility_enum in PostgreSQL, in its order.
 *
 * Bigger picture:
 * It has no default, so whoever writes a version states it and an internal fact never becomes public by omission.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-27
 */
public enum FactVisibility {

    // May be shared with anyone, also outside the organization.
    PUBLIC,

    // For use inside the organization only.
    INTERNAL
}
