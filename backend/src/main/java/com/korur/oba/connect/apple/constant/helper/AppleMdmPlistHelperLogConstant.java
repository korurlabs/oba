package com.korur.oba.connect.apple.constant.helper;

/**
 * Log messages of the MDM property list helper. They give sizes, key counts and exception classes,
 * never a value of the body, because a Mac's message can carry its push tokens and bootstrap token.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AppleMdmPlistHelperLogConstant {

    private AppleMdmPlistHelperLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String MESSAGE_READING = "Reading a device message of {} bytes";
    public static final String MESSAGE_READ = "Read a device message with {} keys";
    public static final String MESSAGE_UNPARSABLE = "A device message could not be parsed: {}";
    public static final String CHECK_IN_READING = "Reading a device check-in of {} bytes";
    public static final String CHECK_IN_READ = "Read a device check-in: messageType={}";
    public static final String CONNECT_READING = "Reading a device connect of {} bytes";
    public static final String CONNECT_READ = "Read a device connect: status={}, commandUuid={}";
    public static final String COMMAND_WRITING = "Writing command {} of type {} for a device";
    public static final String COMMAND_WRITTEN = "Wrote command {} for a device in {} bytes";
    public static final String COMMAND_PIN_ADDING = "Adding a command PIN: present={}";
    public static final String COMMAND_PIN_ADDED = "Command PIN step finished: added={}";
    public static final String ANSWER_READING = "Reading the {} of a device answer of {} characters";
    public static final String ANSWER_READ = "Read the {} of a device answer with {} values";
    public static final String ROTATED_KEY_FINDING = "Looking for the new recovery key of a rotation answer";
    public static final String ROTATED_KEY_FOUND = "Looked for the new recovery key of a rotation answer: found={}";
    public static final String ERROR_CHAIN_READING = "Reading a stored ErrorChain of {} characters";
    public static final String ERROR_CHAIN_READ = "Read a stored ErrorChain: entries={}";
    public static final String ERROR_CHAIN_UNREADABLE = "A stored ErrorChain could not be read as an array";
    public static final String STEP_STARTING = "Starting a device answer step: step={}";
    public static final String STEP_FINISHED = "Finished a device answer step: step={}";
    public static final String PARSER_UNAVAILABLE = "The XML parser for device messages could not be configured";
}
