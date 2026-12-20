package com.korur.oba.connect.apple.fixture;

// 2. Third-party
import com.dd.plist.NSDictionary;

// 3. Java SDK
import java.nio.charset.StandardCharsets;

/**
 * Property list bodies a Mac sends to the MDM endpoints, built at test time with the plist library so
 * they carry the same XML declaration and Apple document type line as a real message.
 *
 * @docType TEST
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
public final class UlakMdmPlistTestData {

    private UlakMdmPlistTestData() {
        throw new UnsupportedOperationException("Test data class should not be instantiated");
    }

    /** The body of a message: the dictionary as XML, with Apple's document type line. */
    public static byte[] body(NSDictionary message) {
        return message.toXMLPropertyList().getBytes(StandardCharsets.UTF_8);
    }

    /** A message of the given type with key and value pairs after it, values as the library accepts them. */
    public static NSDictionary message(String messageType, Object... keysAndValues) {
        NSDictionary message = new NSDictionary();
        message.put("MessageType", messageType);
        // Keys and values come in pairs; an odd count is a mistake in the test, named here instead of as an index error.
        if (keysAndValues.length % 2 != 0) {
            throw new IllegalArgumentException("Keys and values must come in pairs, got " + keysAndValues.length);
        }
        for (int index = 0; index < keysAndValues.length; index += 2) {
            message.put((String) keysAndValues[index], keysAndValues[index + 1]);
        }
        return message;
    }
}
