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

/**
 * The title a section's root page gets when an admin sets the section up, in
 * both content locales. Page content is bilingual whatever the interface
 * language is, so these are written out here instead of read from the
 * messages of the viewer's locale.
 */
export const SECTION_ROOT_TITLES: Record<SectionSlug, { TR: string; EN: string }> = {
  isms: { TR: "BGYS", EN: "ISMS" },
  suppliers: { TR: "Tedarikçi", EN: "Supplier" },
  assets: { TR: "Varlık", EN: "Asset" },
  risks: { TR: "Risk", EN: "Risk" },
  access: { TR: "Erişim", EN: "Access" },
  expirations: { TR: "Süre bitişi", EN: "Expiration" },
  controls: { TR: "Kontrol", EN: "Control" },
  policies: { TR: "Politika", EN: "Policy" },
  evidence: { TR: "Kanıt", EN: "Evidence" },
  audits: { TR: "Tetkik", EN: "Audit" },
  "management-reviews": { TR: "Yönetimin gözden geçirmesi", EN: "Management review" },
  protection: { TR: "Koruma", EN: "Protection" },
  infrastructure: { TR: "Altyapı", EN: "Infrastructure" },
  monitoring: { TR: "İzleme", EN: "Monitoring" },
  guides: { TR: "Rehber", EN: "Guide" },
  recommendations: { TR: "Öneri", EN: "Recommendation" },
  laws: { TR: "Yasa", EN: "Law" },
  incentives: { TR: "Teşvik", EN: "Incentive" },
};
