package com.korur.oba.connect.stalwart.exception;

/**
 * The mail server refused a change for the moment and asks to try it again, because another one changed the same thing.
 * For a caller that does not repeat it this is a failure like any other: a method before it in the same request can
 * have been done.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-26
 * @updated 2026-12-26
 */
public class StalwartConflictException extends StalwartOutcomeUnknownException {
}
