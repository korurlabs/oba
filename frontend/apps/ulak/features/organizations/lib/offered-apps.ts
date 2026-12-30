import { isAppDeployed } from "@oba/shared/constants/apps";
import { OFFERED_APPS, type GrantedApp } from "@oba/shared/features/organizations/schemas";
import type { RuntimeConfig } from "@oba/shared/lib/runtime-config";

/**
 * The apps an admin is offered to grant in this deployment. Mail is offered
 * only where the deployment runs it: elsewhere the app menu leaves Mail out,
 * so a member would get no entry from the grant and it would change nothing.
 */
export function deployedOfferedApps(config: RuntimeConfig): GrantedApp[] {
  return OFFERED_APPS.filter((app) => app !== "MAIL" || isAppDeployed("mail", config));
}
