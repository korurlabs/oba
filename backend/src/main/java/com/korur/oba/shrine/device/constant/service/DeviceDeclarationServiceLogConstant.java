package com.korur.oba.shrine.device.constant.service;

/**
 * Purpose:
 * Log messages of the declaration services.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 */
public final class DeviceDeclarationServiceLogConstant {

    private DeviceDeclarationServiceLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String DECLARATION_SAVING = "Saving device declaration: identifier={}";
    public static final String DECLARATION_SAVED = "Saved device declaration: identifier={}, changed={}";
    public static final String SYNC_TOKENS_READING = "Reading the declaration sync tokens";
    public static final String SYNC_TOKENS_READ = "Read the declaration sync tokens: declarations={}";
    public static final String SYNC_TOKENS_FAILED = "Could not derive the declaration sync tokens";
    public static final String RESPONSE_WRITE_FAILED = "Could not write the declarative management answer";
    public static final String DECLARATIVE_MANAGEMENT_RECEIVED =
            "Declarative management check-in received: enrollmentId={}, endpoint={}";
    public static final String DECLARATIVE_MANAGEMENT_ANSWERED =
            "Declarative management check-in answered: enrollmentId={}, endpoint={}, declarations={}";
}
