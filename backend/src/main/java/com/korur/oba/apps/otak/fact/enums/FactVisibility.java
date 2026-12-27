package com.korur.oba.apps.otak.fact.enums;

/**
 * Whether a version of a fact may be told outside the organization. Mapped by name to the
 * PostgreSQL enum otak_fact_visibility_enum, in its order. It has no default, so whoever writes
 * a version always states it and an internal fact never becomes public by omission.
 */
public enum FactVisibility {

    /**
     * May be shared with anyone, also outside the organization.
     */
    PUBLIC,

    /**
     * For use inside the organization only.
     */
    INTERNAL
}
