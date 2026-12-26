package com.korur.oba.connect.stalwart.util;

// 2. Third-party
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

// 4. Internal
import com.korur.oba.connect.stalwart.constant.StalwartConstant;
import com.korur.oba.connect.stalwart.constant.StalwartJmapConstant;

/**
 * Reads which limit of the mail server a refused request broke.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-26
 * @updated 2026-12-26
 */
public final class StalwartLimitUtil {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private StalwartLimitUtil() {
        throw new UnsupportedOperationException("Utility class");
    }

    /**
     * Tells whether a request was refused because of one limit. Another one, such as a request that is too large, is
     * broken again however often it is sent.
     *
     * @param answer the body of the refusal
     * @param limit  the server's name of the limit
     * @return whether it was that one
     */
    public static boolean isLimitReached(String answer, String limit) {
        try {
            JsonNode problem = JSON.readTree(answer);
            // The server names the kind of the refusal and the limit
            return isNamed(problem, limit);
        } catch (JacksonException exception) {
            // rule-10-no-op -- reason: a refusal that is no JSON names no limit, and the caller logs and reports it
            return false;
        }
    }

    private static boolean isNamed(JsonNode problem, String limit) {
        // Other refusals can name a limit too
        return StalwartConstant.LIMIT_ERROR.equals(problem.path(StalwartJmapConstant.FIELD_TYPE).asString(""))
                && limit.equals(problem.path(StalwartJmapConstant.FIELD_LIMIT).asString(""));
    }
}
