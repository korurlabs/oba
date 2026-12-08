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

/** The asset list with one asset's panel open. */
export function assetDetailHref(assetId: string): string {
  return `${COMPLIANCE_ROUTES.assets}?selected=${encodeURIComponent(assetId)}`;
}

/** The risk list with one risk's panel open. */
export function riskDetailHref(riskId: string): string {
  return `${COMPLIANCE_ROUTES.risks}?selected=${encodeURIComponent(riskId)}`;
}

/**
 * The vulnerability list narrowed to one vulnerability by its exact key. It
 * uses `key`, not the partial `search`, so KVE-1 does not also list KVE-10.
 */
export function vulnerabilityKeyHref(key: string): string {
  return `/vulnerabilities?key=${encodeURIComponent(key)}`;
}

/**
 * The control list narrowed to one control by its exact key, which a linked
 * control opens. It uses `key`, not the partial `search`, so KCTL-1 does not
 * also list KCTL-10 to KCTL-19.
 */
export function controlKeyHref(controlKey: string): string {
  return `${COMPLIANCE_ROUTES.controls}?key=${encodeURIComponent(controlKey)}`;
}
