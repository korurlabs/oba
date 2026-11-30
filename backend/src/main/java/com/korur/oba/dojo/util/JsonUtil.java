package com.korur.oba.dojo.util;

// 1. Framework-level

// 2. Third-party
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

// 4. Internal
import com.korur.oba.dojo.exception.external.InternalProcessException;
import com.korur.oba.dojo.exception.enums.ExceptionInternalError;

/**
 * JSON serialization and deserialization utility.
 */
public final class JsonUtil {

    private JsonUtil() {
        throw new UnsupportedOperationException("Utility class should not be instantiated");
    }

    /**
     * Writes dates as ISO 8601 text (an Instant in UTC with Z, a LocalDate as
     * YYYY-MM-DD), the same form as the REST API, not as epoch numbers. Jackson 3
     * supports java.time without a module and writes dates as text by default.
     */
    private static final ObjectMapper OBJECT_MAPPER = JsonMapper.builder().build();

    /**
     * Converts an object to its JSON string representation.
     */
    public static String toJson(Object object) {
        try {
            return OBJECT_MAPPER.writeValueAsString(object);
        } catch (JacksonException e) {
            throw new InternalProcessException(ExceptionInternalError.JSON_SERIALIZATION, e);
        }
    }

    /**
     * Converts a JSON string to an object of the given class.
     */
    public static <T> T fromJson(String json, Class<T> clazz) {
        try {
            return OBJECT_MAPPER.readValue(json, clazz);
        } catch (JacksonException e) {
            throw new InternalProcessException(ExceptionInternalError.JSON_SERIALIZATION, e);
        }
    }
}
