package com.korur.oba.connect.stalwart.constant;

/**
 * The words of JMAP that Oba sends to Stalwart and looks for in its answers.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
public final class StalwartJmapConstant {

    private StalwartJmapConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    // The names of arguments and of fields in an answer.
    public static final String FIELD_ACCOUNTS = "accounts";
    public static final String FIELD_IS_PERSONAL = "isPersonal";
    public static final String FIELD_METHOD_CALLS = "methodCalls";
    public static final String FIELD_METHOD_RESPONSES = "methodResponses";
    public static final String FIELD_NAME = "name";
    public static final String FIELD_PRIMARY_ACCOUNTS = "primaryAccounts";
    public static final String FIELD_TYPE = "type";
    public static final String FIELD_USING = "using";
}
