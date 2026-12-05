/** The routes of the Compliance pages, for the sidebar group and the links between pages. */
export const COMPLIANCE_ROUTES = {
  field: "/compliance",
  assets: "/compliance/assets",
  risks: "/compliance/risks",
  requirements: "/compliance/requirements",
  controls: "/compliance/controls",
  evidence: "/compliance/evidence",
} as const;

/** The control list narrowed to one control by its key, which a linked control opens. */
export function controlSearchHref(controlKey: string): string {
  return `${COMPLIANCE_ROUTES.controls}?search=${encodeURIComponent(controlKey)}`;
}
