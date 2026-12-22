package com.korur.oba.connect.apple.constant;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.regex.Pattern;

// 4. Internal

/**
 * Names and patterns used to open the FileVault recovery key a Mac escrowed to its organization's
 * escrow certificate. Kept final with a private constructor to prevent instantiation or extension.
 */
public final class FileVaultEscrowConstant {

    private FileVaultEscrowConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    // Names the escrowed value in log lines; the value itself is never logged.
    public static final String RECOVERY_KEY_LABEL = "escrowed FileVault recovery key";
    public static final String PLIST_MARKER = "<plist";
    // The opened envelope is a property list whose RecoveryKey string is the key the user types.
    public static final Pattern RECOVERY_KEY_IN_PLIST =
            Pattern.compile("<key>RecoveryKey</key>\\s*<string>([^<]+)</string>");
    public static final Pattern WHITESPACE = Pattern.compile("\\s");
    // A personal recovery key is 24 letters and digits in six hyphenated groups of four, the form the
    // user types at the Mac's unlock screen. A key is taken in at check-in only in the form a reveal shows.
    public static final Pattern RECOVERY_KEY_FORMAT = Pattern.compile("[A-Z0-9]{4}(?:-[A-Z0-9]{4}){5}");
}
