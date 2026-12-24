package com.korur.oba.shrine.device.constant.service;

/**
 * Purpose:
 * Log messages of the declaration services.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-24
 */
public final class DeviceDeclarationServiceLogConstant {

    private DeviceDeclarationServiceLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String DECLARATION_SAVING = "Saving device declaration: identifier={}";
    public static final String DECLARATION_SAVED = "Saved device declaration: identifier={}, changed={}";
    public static final String UPDATE_ENFORCEMENT_FINDING = "Finding the applied update enforcement";
    public static final String UPDATE_ENFORCEMENT_FOUND =
            "Found the applied update enforcement: stored={}, applied={}";
    public static final String STEP_STARTING = "Starting a device declaration step: step={}";
    public static final String STEP_FINISHED = "Finished a device declaration step: step={}";
    public static final String SYNC_TOKENS_READING = "Reading the declaration sync tokens";
    public static final String SYNC_TOKENS_READ = "Read the declaration sync tokens: declarations={}";
    public static final String SYNC_TOKENS_FAILED = "Could not derive the declaration sync tokens";
    public static final String RESPONSE_WRITE_FAILED = "Could not write the declarative management answer";
    public static final String DECLARATIVE_MANAGEMENT_ANSWER_BUILDING =
            "Building the declarative management answer: endpoint={}";
    public static final String DECLARATIVE_MANAGEMENT_ANSWER_BUILT =
            "Built the declarative management answer: endpoint={}, declarations={}";
    public static final String DECLARATION_ANSWER_BUILDING = "Building the declaration answer: endpoint={}";
    public static final String DECLARATION_ANSWER_BUILT = "Built the declaration answer: endpoint={}, type={}";
    public static final String STATUS_REPORT_SAVING = "Saving a declaration status report: deviceId={}";
    public static final String STATUS_REPORT_SAVED =
            "Saved a declaration status report: deviceId={}, replaced={}, statuses={}";
    public static final String STATUS_REPORT_UNREADABLE = "Refused a status report that is not JSON: deviceId={}";
    public static final String STATUS_STEP_STARTING = "Starting a status report step: step={}, deviceId={}";
    public static final String STATUS_STEP_FINISHED = "Finished a status report step: step={}, deviceId={}, result={}";
}
