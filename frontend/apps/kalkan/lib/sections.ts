/**
 * The sections of Kalkan, in the order and groups of the sidebar. A section
 * has no type of its own on the server: it is the root page whose slug equals
 * the route segment, so `/policies` shows the tree under the root `policies`.
 * Each slug is also the key of the section's label under `sidebar.sections`.
 * The groups follow an ISO/IEC 27001 library: the management system with its
 * registers and records, the technology it protects, and the law it rests on.
 */
export const SECTION_GROUPS = [
  {
    key: "isms",
    slugs: [
      "isms",
      "suppliers",
      "assets",
      "risks",
      "access",
      "expirations",
      "controls",
      "policies",
      "evidence",
      "audits",
      "management-reviews",
    ],
  },
  {
    key: "technology",
    slugs: ["protection", "infrastructure", "monitoring", "guides", "recommendations"],
  },
  { key: "legal", slugs: ["laws", "incentives"] },
] as const;

export type SectionGroupKey = (typeof SECTION_GROUPS)[number]["key"];
export type SectionSlug = (typeof SECTION_GROUPS)[number]["slugs"][number];

/** Every section slug, in sidebar order. */
export const SECTION_SLUGS: readonly SectionSlug[] = SECTION_GROUPS.flatMap((group) => group.slugs);

/** Whether `value` names a section, so a route can answer 404 for any other segment. */
export function isSectionSlug(value: string): value is SectionSlug {
  return (SECTION_SLUGS as readonly string[]).includes(value);
}
