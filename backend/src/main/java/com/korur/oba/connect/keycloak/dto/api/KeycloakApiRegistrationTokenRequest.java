package com.korur.oba.connect.keycloak.dto.api;

/**
 * Purpose:
 * Asks the login server for the registration token of one Mac.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 * @param serialNumber the serial number of the Mac
 * @param hardwareUuid the hardware UUID of the Mac
 */
public record KeycloakApiRegistrationTokenRequest(String serialNumber, String hardwareUuid) {
}
