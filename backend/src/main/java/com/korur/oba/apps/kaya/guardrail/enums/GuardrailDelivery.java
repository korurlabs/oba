package com.korur.oba.apps.kaya.guardrail.enums;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * How far one AI tool enforces a guardrail, the word in each tool cell of the Guardrails page.
 *
 * - ENFORCED: Kaya renders every pattern or the hook for the tool.
 * - PARTIAL: Kaya renders some patterns; the cell lists the others.
 * - NOT_MAPPED: the tool has no control Kaya can render the guardrail to; the cell says why.
 */
public enum GuardrailDelivery {
    ENFORCED,
    PARTIAL,
    NOT_MAPPED
}
