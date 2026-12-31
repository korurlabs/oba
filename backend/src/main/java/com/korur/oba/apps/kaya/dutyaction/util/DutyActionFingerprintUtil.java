package com.korur.oba.apps.kaya.dutyaction.util;

// 1. Framework-level

// 2. Third-party
import org.apache.commons.codec.digest.DigestUtils;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.TreeMap;

// 4. Internal
import com.korur.oba.apps.kaya.dutyaction.enums.DutyActionKind;

/**
 * Purpose:
 * Builds the fingerprint by which a duty recognises an action that was already proposed for it.
 *
 * Bigger picture:
 * An agent can propose the same action again in a later run or in other words. The fingerprint is stored with the
 * {@link com.korur.oba.apps.kaya.dutyaction.entity.DutyActionProposal}, so a repeat is found without comparing the
 * values themselves. Kept final with a private constructor to prevent instantiation or extension.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2026-12-31
 */
public final class DutyActionFingerprintUtil {

    private DutyActionFingerprintUtil() {
        throw new UnsupportedOperationException("Utility class should not be instantiated");
    }

    /**
     * Purpose:
     * Gives the same fingerprint for the same kind and values, in whatever order the values were sent, and another
     * one for any difference in them.
     *
     * Bigger picture:
     * The reason and the expectation are not part of the fingerprint, so the same action with another reason is still
     * a repeat. The kind and the values must first have passed the checks of
     * {@link com.korur.oba.apps.kaya.dutyaction.validator.DutyActionProposalValidator}: a text with an unpaired
     * surrogate turns into a question mark in {@link String#getBytes(java.nio.charset.Charset)}, and two different
     * values could then look equal.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-31
     * @updated 2026-12-31
     * @param kind   the kind of action
     * @param values the checked values of the action, by name
     * @return the SHA-256 of the kind and the values, as 64 lower-case hexadecimal characters
     */
    public static String fingerprint(DutyActionKind kind, Map<String, String> values) {
        // Write the action as one text that is the same for every order of the values.
        String canonicalText = buildCanonicalText(kind, values);
        // The digest has a fixed length, however many values the action has.
        return DigestUtils.sha256Hex(canonicalText.getBytes(StandardCharsets.UTF_8));
    }

    // The kind and then each name with its value. The length before each part keeps text that moves from a name into
    // its value from giving the same text.
    private static String buildCanonicalText(DutyActionKind kind, Map<String, String> values) {
        String kindName = kind.name();
        StringBuilder canonicalText = new StringBuilder();
        canonicalText.append(kindName.length()).append(':').append(kindName);
        // Add every value in the order of the names, so the order in which the agent sent them does not count.
        for (Map.Entry<String, String> value : new TreeMap<>(values).entrySet()) {
            canonicalText.append(value.getKey().length()).append(':').append(value.getKey());
            canonicalText.append(value.getValue().length()).append(':').append(value.getValue());
        }
        return canonicalText.toString();
    }
}
