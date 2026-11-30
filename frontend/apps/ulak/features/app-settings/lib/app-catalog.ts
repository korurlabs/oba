import { GRANTED_APP_OF, OBA_APP_IDS, type ObaAppId } from "@oba/shared/constants/apps";

/**
 * The apps an organization grants to its members, in catalogue order. Ulak
 * and Account are left out: they have no grant and no settings.
 */
export const GRANTABLE_APP_IDS: readonly ObaAppId[] = OBA_APP_IDS.filter(
  (appId) => GRANTED_APP_OF[appId] !== undefined
);

/**
 * The settings page of each app that has settings. An app gains settings by
 * one entry here, one summary on its overview card and one page.
 */
export const SETTINGS_HREF_OF: Partial<Record<ObaAppId, string>> = {
  kazan: "/settings/apps/kazan",
};

/** The page where owners and admins grant apps, which every no-access state leads to. */
export const ACCESS_HREF = "/access";
