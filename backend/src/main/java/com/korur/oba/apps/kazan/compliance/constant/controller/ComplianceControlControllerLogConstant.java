package com.korur.oba.apps.kazan.compliance.constant.controller;

/**
 * Log message constants for control controller operations.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ComplianceControlControllerLogConstant {

    private ComplianceControlControllerLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String CONTROL_LIST_REQUEST = "Received request to list controls";
    public static final String CONTROL_LIST_COMPLETED = "List controls request completed";

    public static final String CONTROL_GET_BY_KEY_REQUEST = "Received request to get control by key";
    public static final String CONTROL_GET_BY_KEY_COMPLETED = "Get control by key request completed";

    public static final String CONTROL_CREATE_REQUEST = "Received request to create control";
    public static final String CONTROL_CREATE_COMPLETED = "Create control request completed";

    public static final String CONTROL_UPDATE_REQUEST = "Received request to update control";
    public static final String CONTROL_UPDATE_COMPLETED = "Update control request completed";

    public static final String CONTROL_OUTCOME_REQUEST = "Received request to set control outcome";
    public static final String CONTROL_OUTCOME_COMPLETED = "Set control outcome request completed";

    public static final String CONTROL_STATUS_REQUEST = "Received request to set control status";
    public static final String CONTROL_STATUS_COMPLETED = "Set control status request completed";

    public static final String CONTROL_DELETE_REQUEST = "Received request to delete control";
    public static final String CONTROL_DELETE_COMPLETED = "Delete control request completed";
}
