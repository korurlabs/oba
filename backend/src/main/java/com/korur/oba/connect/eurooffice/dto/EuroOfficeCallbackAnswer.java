package com.korur.oba.connect.eurooffice.dto;

/**
 * The answer the editor server expects to a save callback: {@code {"error":0}} when it was handled; any other
 * value makes it keep the changes and report the error.
 *
 * @param error 0 when handled, otherwise the failure
 */
public record EuroOfficeCallbackAnswer(int error) {
}
