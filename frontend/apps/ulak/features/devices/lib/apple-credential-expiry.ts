import type { AppleConnection } from "@/features/integrations/schemas";

/**
 * How long before its end a credential is warned about. Matches the lead of
 * the daily check that opens a ticket and emails the admins, so the banner,
 * the ticket and the first email start on the same day.
 */
export const APPLE_CREDENTIAL_WARNING_DAYS = 30;

const DAY_MS = 24 * 60 * 60 * 1000;

/** The credentials a connection holds with an end, in the order the Integrations page lists them. */
export const APPLE_CREDENTIAL_FIELDS = [
  "abmCertificateNotAfter",
  "abmTokenNotAfter",
  "apnsCertificateNotAfter",
  "deviceCaNotAfter",
  "profileSigningNotAfter",
  "filevaultEscrowNotAfter",
] as const satisfies readonly (keyof AppleConnection)[];

export type AppleCredentialField = (typeof APPLE_CREDENTIAL_FIELDS)[number];

export interface EndingAppleCredential {
  field: AppleCredentialField;
  notAfter: string;
  ended: boolean;
}

/**
 * The credentials of the connection that end within the warning window or
 * have ended. A token or push certificate not uploaded yet has no end and is
 * left out: the Integrations page asks for it instead.
 */
export function findEndingAppleCredentials(
  connection: AppleConnection,
  now: Date
): EndingAppleCredential[] {
  const windowEnd = now.getTime() + APPLE_CREDENTIAL_WARNING_DAYS * DAY_MS;
  const ending: EndingAppleCredential[] = [];
  for (const field of APPLE_CREDENTIAL_FIELDS) {
    const notAfter = connection[field];
    if (!notAfter) continue;
    const end = new Date(notAfter).getTime();
    if (end <= windowEnd) {
      ending.push({ field, notAfter, ended: end <= now.getTime() });
    }
  }
  return ending;
}
