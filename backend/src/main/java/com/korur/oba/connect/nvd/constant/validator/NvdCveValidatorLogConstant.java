package com.korur.oba.connect.nvd.constant.validator;

/**
 * Log messages of {@link com.korur.oba.connect.nvd.validator.NvdCveValidator}.
 */
public final class NvdCveValidatorLogConstant {

    private NvdCveValidatorLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String CHECKING_PAGE = "Checking the NVD page of {}:{}: results={}, total={}";
    public static final String PAGE_TOO_LARGE = "NVD page of {}:{} is larger than any real one: results={}, total={}";
    public static final String PAGE_CHECKED = "Checked the NVD page of {}:{}";
}
