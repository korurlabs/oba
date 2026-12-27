package com.korur.oba.apps.otak.fact.constant;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.dojo.constant.CommonConstant;

/**
 * Purpose:
 * Holds the limits, patterns and messages of a fact request, so the checks on its fields share one definition, and
 * the field that the facts list is sorted by.
 *
 * Bigger picture:
 * A person approves a fact by what they read, so the visible text pattern refuses every character in its text and
 * source that shows as nothing or reorders the text, except tabs and line breaks.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-27
 */
public final class FactConstant {

    private FactConstant() {
    }

    // Property of the fact entity, not a column name.
    public static final String FIELD_KEY = "key";

    public static final int KEY_MAX_LENGTH = 100;
    public static final int TEXT_MAX_LENGTH = 4000;
    public static final int SOURCE_MAX_LENGTH = 500;
    // The group is possessive, as Java matches a plain one recursively and a very long key could overflow the stack.
    public static final String KEY_PATTERN = "^[A-Z0-9]+(-[A-Z0-9]+)*+$";
    public static final String VISIBLE_TEXT_PATTERN = CommonConstant.VISIBLE_TEXT_PATTERN;

    public static final String KEY_REQUIRED_MESSAGE = "Key is required";
    public static final String KEY_SIZE_MESSAGE = "Key can not be longer than 100 characters";
    public static final String KEY_PATTERN_MESSAGE = "Key must be upper-case letters and digits in groups joined by single hyphens";
    public static final String TEXT_REQUIRED_MESSAGE = "Text is required";
    public static final String TEXT_SIZE_MESSAGE = "Text can not be longer than 4000 characters";
    public static final String SOURCE_REQUIRED_MESSAGE = "Source is required";
    public static final String SOURCE_SIZE_MESSAGE = "Source can not be longer than 500 characters";
    public static final String VISIBLE_TEXT_MESSAGE = "Invisible and control characters are not allowed";
    public static final String END_DATE_REQUIRED_MESSAGE = "End date is required";
    public static final String VISIBILITY_REQUIRED_MESSAGE = "Visibility is required";
    public static final String OWNER_REQUIRED_MESSAGE = "Owner is required";
}
