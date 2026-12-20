import { afterEach, describe, expect, test } from "bun:test";
import {
  MissionRank,
  TICKET_EXPIRATION_FIRST_REMINDER_DAYS_DEFAULT,
  TicketPriority,
  TicketType,
  ticketFormSchema,
  type TicketDetailResponse,
  type TicketExpirationResponse,
} from "../schemas";
import {
  EMPTY_TICKET_EXPIRATION_FORM_VALUES,
  expiresAtOfPickedDay,
  isTicketExpirationFormComplete,
  ticketExpirationFormValues,
  ticketExpirationRequestFields,
  toExpirationRequest,
} from "./ticket-expiration-form";
import { toTicketUpdateRequest } from "./ticket-update-payload";

/**
 * The time zone of this process, which Bun applies to every later Date. The
 * tests set it to view a picked day from both sides of UTC.
 */
const env = process.env as Record<string, string | undefined>;
const ZONE_VARIABLE = "TZ";
const originalTimeZone = env[ZONE_VARIABLE];

function setTimeZone(zone: string | undefined): void {
  if (zone === undefined) {
    delete env[ZONE_VARIABLE];
  } else {
    env[ZONE_VARIABLE] = zone;
  }
}

afterEach(() => {
  setTimeZone(originalTimeZone);
});

/** 15 March 2027 as the date picker gives it: midnight of the viewer's day. */
function pickedDay(): Date {
  return new Date(2027, 2, 15);
}

function completeValues(overrides: Record<string, unknown> = {}) {
  return {
    type: TicketType.EXPIRATION,
    expirationType: "CERTIFICATE" as const,
    expirationExpiresOn: pickedDay(),
    expirationFirstReminderDays: 90,
    expirationRenewalMonths: 12,
    expirationAssetId: "asset-1",
    ...overrides,
  };
}

function formValues(overrides: Record<string, unknown> = {}) {
  return {
    title: "Renew the TLS certificate",
    priority: TicketPriority.MEDIUM,
    missionRank: MissionRank.M,
    ...completeValues(),
    ...overrides,
  };
}

function issuePaths(values: Record<string, unknown>): string[] {
  const result = ticketFormSchema.safeParse(values);
  return result.success ? [] : result.error.issues.map((issue) => issue.path.join("."));
}

const storedExpiration: TicketExpirationResponse = {
  type: "DOMAIN",
  expiresAt: "2027-03-15T14:59:59.999Z",
  firstReminderDays: 60,
  renewalMonths: null,
  assetId: "asset-2",
  assetKey: "KAST-02",
  assetName: "korur.com",
};

describe("expiresAtOfPickedDay", () => {
  test("is the end of the picked day in a zone west of UTC, as a UTC instant", () => {
    setTimeZone("America/Los_Angeles");
    expect(expiresAtOfPickedDay(pickedDay())).toBe("2027-03-16T06:59:59.999Z");
  });

  test("is the end of the picked day in a zone east of UTC, as a UTC instant", () => {
    setTimeZone("Asia/Tokyo");
    expect(expiresAtOfPickedDay(pickedDay())).toBe("2027-03-15T14:59:59.999Z");
  });

  test("reads back as the picked day for the viewer who picked it", () => {
    for (const zone of ["America/Los_Angeles", "Asia/Tokyo", "UTC"]) {
      setTimeZone(zone);
      const expiresAt = expiresAtOfPickedDay(pickedDay());
      const shown = ticketExpirationFormValues({
        expiration: { ...storedExpiration, expiresAt },
      }).expirationExpiresOn;
      expect(shown?.getFullYear()).toBe(2027);
      expect(shown?.getMonth()).toBe(2);
      expect(shown?.getDate()).toBe(15);
      expect(shown?.getHours()).toBe(0);
    }
  });
});

describe("ticketExpirationRequestFields", () => {
  test("sends the details of an expiration with the end of the picked day", () => {
    setTimeZone("Asia/Tokyo");
    expect(ticketExpirationRequestFields(completeValues())).toEqual({
      expiration: {
        type: "CERTIFICATE",
        expiresAt: "2027-03-15T14:59:59.999Z",
        firstReminderDays: 90,
        renewalMonths: 12,
        assetId: "asset-1",
      },
    });
  });

  test("sends an empty interval and asset as null, so an update clears them", () => {
    const fields = ticketExpirationRequestFields(
      completeValues({ expirationRenewalMonths: undefined, expirationAssetId: "" })
    );
    expect(fields.expiration?.renewalMonths).toBeNull();
    expect(fields.expiration?.assetId).toBeNull();
    const noAsset = ticketExpirationRequestFields(
      completeValues({ expirationAssetId: undefined })
    );
    expect(noAsset.expiration?.assetId).toBeNull();
  });

  test("sends nothing for another type, so the server never sees details it refuses", () => {
    expect(ticketExpirationRequestFields(completeValues({ type: TicketType.FEATURE }))).toEqual(
      {}
    );
  });

  test("sends nothing while a required field is missing", () => {
    expect(
      ticketExpirationRequestFields(completeValues({ expirationType: undefined }))
    ).toEqual({});
    expect(
      ticketExpirationRequestFields(completeValues({ expirationExpiresOn: null }))
    ).toEqual({});
    expect(
      ticketExpirationRequestFields(completeValues({ expirationFirstReminderDays: undefined }))
    ).toEqual({});
  });

  test("resends the stored instant while the picked day is unchanged, so the expiry never moves", () => {
    setTimeZone("Europe/Amsterdam");
    const stored = { ...storedExpiration, expiresAt: "2027-03-15T14:30:00Z" };
    expect(ticketExpirationRequestFields(completeValues(), stored).expiration?.expiresAt).toBe(
      "2027-03-15T14:30:00Z"
    );
  });

  test("sends the end of the new day once the picked day changes", () => {
    setTimeZone("Europe/Amsterdam");
    const stored = { ...storedExpiration, expiresAt: "2027-03-15T14:30:00Z" };
    const fields = ticketExpirationRequestFields(
      completeValues({ expirationExpiresOn: new Date(2027, 2, 16) }),
      stored
    );
    expect(fields.expiration?.expiresAt).toBe("2027-03-16T22:59:59.999Z");
  });
});

describe("isTicketExpirationFormComplete", () => {
  test("needs the type, the expiry day and the first reminder, not the interval or asset", () => {
    expect(
      isTicketExpirationFormComplete(
        completeValues({ expirationRenewalMonths: undefined, expirationAssetId: undefined })
      )
    ).toBe(true);
    expect(isTicketExpirationFormComplete(completeValues({ expirationExpiresOn: null }))).toBe(
      false
    );
    expect(isTicketExpirationFormComplete(EMPTY_TICKET_EXPIRATION_FORM_VALUES)).toBe(false);
  });
});

describe("ticketExpirationFormValues", () => {
  test("starts a new ticket with the default first reminder and nothing else", () => {
    expect(ticketExpirationFormValues({ expiration: null })).toEqual(
      EMPTY_TICKET_EXPIRATION_FORM_VALUES
    );
    expect(EMPTY_TICKET_EXPIRATION_FORM_VALUES.expirationFirstReminderDays).toBe(
      TICKET_EXPIRATION_FIRST_REMINDER_DAYS_DEFAULT
    );
  });

  test("fills the form from a stored expiration, an empty interval for a one-off", () => {
    setTimeZone("Asia/Tokyo");
    const values = ticketExpirationFormValues({ expiration: storedExpiration });
    expect(values.expirationType).toBe("DOMAIN");
    expect(values.expirationExpiresOn?.getDate()).toBe(15);
    expect(values.expirationFirstReminderDays).toBe(60);
    expect(values.expirationRenewalMonths).toBeUndefined();
    expect(values.expirationAssetId).toBe("asset-2");
  });
});

describe("toExpirationRequest", () => {
  test("sends the stored expiration back unchanged, and null on another type", () => {
    expect(toExpirationRequest(storedExpiration)).toEqual({
      type: "DOMAIN",
      expiresAt: "2027-03-15T14:59:59.999Z",
      firstReminderDays: 60,
      renewalMonths: null,
      assetId: "asset-2",
    });
    expect(toExpirationRequest(null)).toBeNull();
  });

  test("keeps the stored expiration in a full update that does not touch it", () => {
    const detail = {
      title: "Renew korur.com",
      type: "EXPIRATION",
      status: "TODO",
      priority: "MEDIUM",
      percentage: 0,
      version: 3,
      expiration: storedExpiration,
    } as TicketDetailResponse;
    expect(toTicketUpdateRequest(detail, { title: "Renew the domain" }).expiration).toEqual(
      toExpirationRequest(storedExpiration)
    );
  });
});

describe("ticketFormSchema for an expiration", () => {
  test("accepts a complete expiration with an empty interval", () => {
    expect(issuePaths(formValues({ expirationRenewalMonths: "" }))).toEqual([]);
  });

  test("needs the expiration type, expiry day and first reminder", () => {
    expect(
      issuePaths(
        formValues({
          expirationType: undefined,
          expirationExpiresOn: null,
          expirationFirstReminderDays: "",
        })
      )
    ).toEqual(["expirationType", "expirationExpiresOn", "expirationFirstReminderDays"]);
  });

  test("keeps the first reminder within 1 to 365 days and the interval within 1 to 120 months", () => {
    expect(issuePaths(formValues({ expirationFirstReminderDays: "0" }))).toEqual([
      "expirationFirstReminderDays",
    ]);
    expect(issuePaths(formValues({ expirationFirstReminderDays: "366" }))).toEqual([
      "expirationFirstReminderDays",
    ]);
    expect(issuePaths(formValues({ expirationFirstReminderDays: "365" }))).toEqual([]);
    expect(issuePaths(formValues({ expirationRenewalMonths: "121" }))).toEqual([
      "expirationRenewalMonths",
    ]);
    expect(issuePaths(formValues({ expirationRenewalMonths: "1.5" }))).toEqual([
      "expirationRenewalMonths",
    ]);
    expect(issuePaths(formValues({ expirationRenewalMonths: "120" }))).toEqual([]);
  });

  test("needs nothing on another ticket type", () => {
    expect(
      issuePaths(
        formValues({
          type: TicketType.FEATURE,
          expirationType: undefined,
          expirationExpiresOn: null,
          expirationFirstReminderDays: undefined,
        })
      )
    ).toEqual([]);
  });
});
