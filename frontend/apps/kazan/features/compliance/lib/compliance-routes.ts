/** The routes of the Compliance pages, for the sidebar group and the links between pages. */
export const COMPLIANCE_ROUTES = {
  score: "/compliance",
  assets: "/compliance/assets",
  risks: "/compliance/risks",
  requirements: "/compliance/requirements",
  policies: "/compliance/policies",
  controls: "/compliance/controls",
  evidence: "/compliance/evidence",
} as const;

/** One item's page under its register: the register's path and the encoded reference. */
function itemHref(registerPath: string, ref: string): string {
  return `${registerPath}/${encodeURIComponent(ref)}`;
}

/**
 * An asset's page. Its key is the reference; a find that has no key yet is
 * addressed by its id, which the page accepts as well.
 */
export function assetHref(keyOrId: string): string {
  return itemHref(COMPLIANCE_ROUTES.assets, keyOrId);
}

/** A risk's page, by its key such as KRSK-07. */
export function riskHref(key: string): string {
  return itemHref(COMPLIANCE_ROUTES.risks, key);
}

/** A control's page, by its key such as KCTL-23. */
export function controlHref(key: string): string {
  return itemHref(COMPLIANCE_ROUTES.controls, key);
}

/** An evidence item's page, by its key such as KEVD-07. */
export function evidenceHref(key: string): string {
  return itemHref(COMPLIANCE_ROUTES.evidence, key);
}

/** A policy's page, by its key such as KPOL-07. */
export function policyHref(key: string): string {
  return itemHref(COMPLIANCE_ROUTES.policies, key);
}

/**
 * An ISO 27001 requirement's page, by its code such as A.8.13. The page
 * builds the requirement's key from the framework and the code.
 */
export function requirementHref(code: string): string {
  return itemHref(COMPLIANCE_ROUTES.requirements, code);
}

/**
 * The vulnerability list narrowed to one vulnerability by its exact key. It
 * uses `key`, not the partial `search`, so KVE-1 does not also list KVE-10.
 */
export function vulnerabilityKeyHref(key: string): string {
  return `/vulnerabilities?key=${encodeURIComponent(key)}`;
}
