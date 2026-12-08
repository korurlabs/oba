/**
 * Query-key factory for the app settings of an organization.
 *
 * Not marked "use client": the section pages' server prefetch imports these
 * keys to fill the cache under the exact keys the client hooks read.
 *
 * Keys start with the organization id, so that `organization(orgId)` matches
 * every app setting of that organization.
 */
export const APP_SETTING_KEYS = {
  all: ["appSettings"] as const,
  organization: (orgId: string) => [...APP_SETTING_KEYS.all, orgId] as const,
  keyPrefixes: (orgId: string) => [...APP_SETTING_KEYS.organization(orgId), "keyPrefixes"] as const,
};
