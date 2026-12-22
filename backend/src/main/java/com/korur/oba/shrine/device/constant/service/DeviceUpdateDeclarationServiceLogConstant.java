package com.korur.oba.shrine.device.constant.service;

/**
 * Purpose:
 * Log messages of storing the macOS update declarations. They name identifiers and outcomes, never a
 * payload.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
public final class DeviceUpdateDeclarationServiceLogConstant {

    private DeviceUpdateDeclarationServiceLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String UPDATE_DECLARATIONS_SAVING = "Saving the macOS update declarations";
    public static final String UPDATE_DECLARATIONS_SAVED = "Saved the macOS update declarations: "
            + "enforcementChanged={}, subscriptionsChanged={}, activationChanged={}";
    public static final String TARGET_RELEASE_MISSING = "No Apple security release of the baseline's major "
            + "version is stored yet, so no update enforcement is saved: majorVersion={}";
    public static final String STEP_STARTING = "Starting an update declaration step: step={}";
    public static final String STEP_FINISHED = "Finished an update declaration step: step={}, result={}";
}
