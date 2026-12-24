import { isSameDay, startOfDay } from "date-fns";
import { endOfLocalDayIso, toDateOnly } from "@oba/shared/lib/date-only";
import { parseInstant } from "@oba/shared/lib/format-instant";
import {
  TICKET_EXPIRATION_FIRST_REMINDER_DAYS_DEFAULT,
  TicketType,
  type TicketDetailResponse,
  type TicketExpirationRequest,
  type TicketExpirationResponse,
  type TicketFormValues,
} from "../schemas";

/** The expiration fields of the ticket form. */
export type TicketExpirationFormValues = Pick<
  TicketFormValues,
  | "expirationType"
  | "expirationExpiresOn"
  | "expirationFirstReminderDays"
  | "expirationRenewalMonths"
  | "expirationAssetId"
>;

/** The expiration fields of a new ticket, or of a ticket of another type. */
export const EMPTY_TICKET_EXPIRATION_FORM_VALUES: TicketExpirationFormValues = {
  expirationType: undefined,
  expirationExpiresOn: null,
  expirationFirstReminderDays: TICKET_EXPIRATION_FIRST_REMINDER_DAYS_DEFAULT,
  expirationRenewalMonths: undefined,
  expirationAssetId: undefined,
};

/**
 * The expiration fields of a loaded ticket; empty for a ticket that is not an
 * expiration. The stored instant is shown as the viewer's calendar day it
 * falls on, which is the day that was picked when it was saved.
 */
export function ticketExpirationFormValues(
  ticket: Pick<TicketDetailResponse, "expiration">
): TicketExpirationFormValues {
  const expiration = ticket.expiration;
  if (!expiration) {
    return { ...EMPTY_TICKET_EXPIRATION_FORM_VALUES };
  }
  const expiresAt = parseInstant(expiration.expiresAt);
  return {
    expirationType: expiration.type,
    expirationExpiresOn: expiresAt ? startOfDay(expiresAt) : null,
    expirationFirstReminderDays: expiration.firstReminderDays,
    expirationRenewalMonths: expiration.renewalMonths ?? undefined,
    expirationAssetId: expiration.assetId ?? undefined,
  };
}

/**
 * The expiration part of a create or update request. Only an EXPIRATION
 * ticket sends it, because the server refuses it on any other type; an update
 * of another type leaves it out, so the base request keeps the stored null.
 * An update replaces the stored details whole, so an empty interval or asset
 * goes as null and clears it.
 * An update resends the stored instant while the picked day is unchanged: a
 * moved expiry starts the reminder steps again, so an unrelated save keeps it.
 */
export function ticketExpirationRequestFields(
  values: Pick<TicketFormValues, "type"> & TicketExpirationFormValues,
  stored?: TicketExpirationResponse | null
): { expiration?: TicketExpirationRequest } {
  if (
    values.type !== TicketType.EXPIRATION ||
    !values.expirationType ||
    !values.expirationExpiresOn ||
    values.expirationFirstReminderDays === undefined
  ) {
    return {};
  }
  const storedAt = parseInstant(stored?.expiresAt);
  return {
    expiration: {
      type: values.expirationType,
      expiresAt:
        stored && storedAt && isSameDay(values.expirationExpiresOn, storedAt)
          ? stored.expiresAt
          : endOfLocalDayIso(toDateOnly(values.expirationExpiresOn)),
      firstReminderDays: values.expirationFirstReminderDays,
      renewalMonths: values.expirationRenewalMonths ?? null,
      assetId: values.expirationAssetId || null,
    },
  };
}

/** The stored expiration as a full update sends it back; null on another type. */
export function toExpirationRequest(
  expiration: TicketExpirationResponse | null | undefined
): TicketExpirationRequest | null {
  if (!expiration) return null;
  return {
    type: expiration.type,
    expiresAt: expiration.expiresAt,
    firstReminderDays: expiration.firstReminderDays,
    renewalMonths: expiration.renewalMonths ?? null,
    assetId: expiration.assetId ?? null,
  };
}

/** Whether the expiration fields hold everything a new expiration needs. */
export function isTicketExpirationFormComplete(values: TicketExpirationFormValues): boolean {
  return !!ticketExpirationRequestFields({ ...values, type: TicketType.EXPIRATION }).expiration;
}
