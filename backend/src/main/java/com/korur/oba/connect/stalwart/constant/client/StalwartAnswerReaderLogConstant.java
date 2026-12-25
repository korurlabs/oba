package com.korur.oba.connect.stalwart.constant.client;

/**
 * Log message of reading an answer of Stalwart. It names the kind of record and of failure only, never a value.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
public final class StalwartAnswerReaderLogConstant {

    private StalwartAnswerReaderLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String ANSWER_UNREADABLE = "Stalwart answered something Oba cannot read: record={}, cause={}";
}
