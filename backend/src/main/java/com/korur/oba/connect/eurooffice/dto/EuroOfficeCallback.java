package com.korur.oba.connect.eurooffice.dto;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

// 4. Internal
import com.korur.oba.connect.eurooffice.constant.EuroOfficeConstant;

/**
 * The save callback of the editor server, read from the verified token's payload, which is the body of record.
 *
 * @param key      the document key the editing session was opened with
 * @param status   the editor's status; 0 when the payload has none
 * @param url      the address of the edited file, for a save
 * @param users    the ids of the editors, the last editor first for a save
 * @param filetype the type of the edited file
 */
public record EuroOfficeCallback(String key, int status, String url, List<String> users, String filetype) {

    /**
     * Reads a callback from the verified payload. A field of the wrong type is read as missing, so a malformed
     * callback is answered by the rules for a missing value instead of failing the request.
     *
     * @param payload the verified token's payload
     * @return the callback
     */
    public static EuroOfficeCallback fromPayload(Map<String, Object> payload) {
        int status = 0;
        if (payload.get(EuroOfficeConstant.CALLBACK_FIELD_STATUS) instanceof Number number) {
            status = number.intValue();
        }
        List<String> users = new ArrayList<>();
        if (payload.get(EuroOfficeConstant.CALLBACK_FIELD_USERS) instanceof List<?> listedUsers) {
            for (Object user : listedUsers) {
                if (user instanceof String userId) {
                    users.add(userId);
                }
            }
        }
        return new EuroOfficeCallback(readText(payload, EuroOfficeConstant.CALLBACK_FIELD_KEY), status,
                readText(payload, EuroOfficeConstant.CALLBACK_FIELD_URL), users,
                readText(payload, EuroOfficeConstant.CALLBACK_FIELD_FILETYPE));
    }

    private static String readText(Map<String, Object> payload, String field) {
        if (payload.get(field) instanceof String text) {
            return text;
        }
        return null;
    }
}
