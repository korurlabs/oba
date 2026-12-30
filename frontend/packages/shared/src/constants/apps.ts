import type { AppMark } from "../components/app-marks/app-mark";
import { AccountMark } from "../components/app-marks/account-mark";
import { AdminMark } from "../components/app-marks/admin-mark";
import { ChatMark } from "../components/app-marks/chat-mark";
import { DriveMark } from "../components/app-marks/drive-mark";
import { MailMark } from "../components/app-marks/mail-mark";
import { PagesMark } from "../components/app-marks/pages-mark";
import { RelationsMark } from "../components/app-marks/relations-mark";
import { SkillsMark } from "../components/app-marks/skills-mark";
import { VaultMark } from "../components/app-marks/vault-mark";
import { WorkMark } from "../components/app-marks/work-mark";
import type { GrantedApp } from "../features/users/schema";
import { getRuntimeConfig, type RuntimeConfig } from "../lib/runtime-config";

/** Identifier of an Oba web app; also its key under `apps` in the shared locales. */
export type ObaAppId =
  "kazan" | "skills" | "kalkan" | "otak" | "drive" | "chat" | "mail" | "ulak" | "account";

/**
 * An app of the app menu; also its key under `apps` in the shared locales.
 * Vault is another product, not an Oba web app, so it has no session and no
 * place in the lists that drive those.
 */
export type MenuAppId = Exclude<ObaAppId, "account"> | "vault";

export interface MenuApp {
  id: MenuAppId;
  /** Absolute address the menu opens. */
  url: string;
  mark: AppMark;
}

/**
 * Origin of an app in this deployment, read at run time (see `getRuntimeConfig`).
 * In the browser it is available once `RuntimeConfigProvider` has rendered, so
 * call it while rendering or later, never at module load.
 */
export function appUrl(id: ObaAppId): string {
  return getRuntimeConfig().appUrls[id];
}

/**
 * Ulak paths other apps link to. Ulak holds the screens of organization owners and admins.
 * Each link is a getter, resolved on read against the run-time origin, so it
 * must be read while rendering or later, never at module load.
 */
export const ULAK_LINKS = {
  get organizations(): string {
    return appUrl("ulak");
  },
  get azureIntegrations(): string {
    return `${appUrl("ulak")}/integrations/azure`;
  },
};

/**
 * Account paths other apps link to. Account holds the pages every user manages for themselves.
 * Getters, like `ULAK_LINKS`, for the same reason.
 */
export const ACCOUNT_LINKS = {
  get profile(): string {
    return appUrl("account");
  },
  get invitations(): string {
    return `${appUrl("account")}/invitations`;
  },
  get newOrganization(): string {
    return `${appUrl("account")}/organizations/new`;
  },
  get onboarding(): string {
    return `${appUrl("account")}/onboarding`;
  },
  get notifications(): string {
    return `${appUrl("account")}/notifications`;
  },
};

/**
 * The account onboarding page, returning the user to `callbackUrl` afterwards.
 * Account serves another origin, so a path is made absolute against the
 * calling app's own base URL; an absolute `callbackUrl` is kept as it is.
 */
export function accountOnboardingUrl(callbackUrl: string, appBaseUrl: string): string {
  const url = new URL(ACCOUNT_LINKS.onboarding);
  url.searchParams.set("callbackUrl", new URL(callbackUrl, appBaseUrl).href);
  return url.href;
}

/**
 * The Oba web apps an organization works in, in catalogue order. Account is
 * not one of them, because it holds the user's own pages.
 */
export const OBA_APP_IDS = [
  "kazan",
  "skills",
  "kalkan",
  "otak",
  "drive",
  "chat",
  "mail",
  "ulak",
] as const satisfies readonly ObaAppId[];

/**
 * The apps of the app menu, in the order it shows them. Account is left out:
 * the profile menu leads to the user's own pages. Mail is listed only where
 * the deployment serves it (see `isAppDeployed`): every other app ships in
 * every deployment, but the chart keeps Mail off by default, and an entry
 * there would lead to Korur's Mail instead of the deployment's own.
 */
export const MENU_APP_IDS = [
  "ulak",
  "kazan",
  "skills",
  "kalkan",
  "otak",
  "chat",
  "mail",
  "drive",
  "vault",
] as const satisfies readonly MenuAppId[];

/**
 * The mark of each app, the same picture its header logo shows, so a user
 * finds an app by the sign they already know from its top bar.
 */
export const APP_MARKS: Record<ObaAppId | MenuAppId, AppMark> = {
  kazan: WorkMark,
  skills: SkillsMark,
  kalkan: PagesMark,
  otak: RelationsMark,
  drive: DriveMark,
  chat: ChatMark,
  mail: MailMark,
  vault: VaultMark,
  ulak: AdminMark,
  account: AccountMark,
};

function menuAppUrl(id: MenuAppId, { appUrls, vaultUrl }: RuntimeConfig): string {
  return id === "vault" ? vaultUrl : appUrls[id];
}

/**
 * Whether this deployment serves the app. Only Mail can be missing: the
 * deployment says so through `mailEnabled` in its run-time configuration.
 */
export function isAppDeployed(id: ObaAppId | MenuAppId, config: RuntimeConfig): boolean {
  return id !== "mail" || config.mailEnabled === true;
}

/** The apps of the app menu that this deployment serves, with their addresses, in menu order. */
export function menuApps(config: RuntimeConfig): MenuApp[] {
  return MENU_APP_IDS.filter((id) => isAppDeployed(id, config)).map((id) => ({
    id,
    url: menuAppUrl(id, config),
    mark: APP_MARKS[id],
  }));
}

/**
 * The grant each web app needs, by app id. Ulak and Account have no entry:
 * Ulak is gated by the organization role and Account is open to every user.
 */
export const GRANTED_APP_OF: Partial<Record<ObaAppId, GrantedApp>> = {
  kazan: "KAZAN",
  skills: "SKILLS",
  kalkan: "KALKAN",
  otak: "OTAK",
  drive: "DRIVE",
  chat: "CHAT",
  mail: "MAIL",
};
