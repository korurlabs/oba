package com.korur.oba.connect.stalwart.constant;

// 3. Java SDK
import java.util.List;

import static com.korur.oba.connect.stalwart.constant.StalwartJmapConstant.*;

/**
 * What Oba asks the mail server for of an event, so an answer never holds more of a calendar than is shown.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
public final class StalwartCalendarConstant {

    private StalwartCalendarConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final List<String> EVENT_PROPERTIES = List.of(FIELD_ID, FIELD_UID, FIELD_TITLE, FIELD_DESCRIPTION,
            FIELD_METHOD, FIELD_UTC_START, FIELD_UTC_END, FIELD_START, FIELD_DURATION, FIELD_TIME_ZONE,
            FIELD_SHOW_WITHOUT_TIME, FIELD_STATUS, FIELD_FREE_BUSY_STATUS, FIELD_LOCATIONS, FIELD_VIRTUAL_LOCATIONS,
            FIELD_PARTICIPANTS);
}
