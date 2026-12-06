/** The routes of the Compliance pages, for the sidebar group and the links between pages. */
export const COMPLIANCE_ROUTES = {
  score: "/compliance",
  requirements: "/compliance/requirements",
  controls: "/compliance/controls",
} as const;

/**
 * The control list narrowed to one control by its exact key, which a linked
 * control opens. It uses `key`, not the partial `search`, so KCTL-1 does not
 * also list KCTL-10 to KCTL-19.
 */
export function controlKeyHref(controlKey: string): string {
  return `${COMPLIANCE_ROUTES.controls}?key=${encodeURIComponent(controlKey)}`;
}
