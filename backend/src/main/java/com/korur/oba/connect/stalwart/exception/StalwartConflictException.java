package com.korur.oba.connect.stalwart.exception;

/**
 * The mail server refused a change for the moment and asks to try it again, because another one changed the same thing.
 * Only a caller that repeats its methods gets it. When that caller gives up it is a failure like any other: a method
 * before the refused one can have been done.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-26
 * @updated 2026-12-26
 */
public class StalwartConflictException extends StalwartOutcomeUnknownException {
}
