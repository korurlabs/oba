import { z } from "zod";
import { instantSchema } from "@oba/shared/lib/date-schemas";
import {
  MemberPositionSchema,
  organizationMemberSchema,
} from "@oba/shared/features/organizations/schemas";
import { userKindFieldsSchema } from "@oba/shared/features/users/schema";

/**
 * Legal entities: the companies an organization issues documents as. They are
 * read by every member and written by an OWNER or ADMIN, through
 * `/legal-entities` with the organization in `X-Organization-ID`.
 *
 * The organization schemas themselves live in `@oba/shared`, because the
 * account app reads them too; legal entities are managed only here, and so
 * are the member fields only Ulak reads.
 */

// ── Field limits ───────────────────────────────────────────────────

/** The backend's column and bean validation limits, so the form refuses what the API would. */
export const LEGAL_ENTITY_LIMITS = {
  shortName: 100,
  legalName: 200,
  country: 3,
  registrationNumber: 50,
  vatNumber: 50,
  street: 200,
  postalCode: 20,
  city: 100,
  governingLaw: 200,
  court: 200,
} as const;

/** The fields that may be empty; the API stores them as null. */
export const LEGAL_ENTITY_OPTIONAL_FIELDS = [
  "registrationNumber",
  "vatNumber",
  "street",
  "postalCode",
  "city",
  "governingLaw",
  "court",
] as const;

export type LegalEntityOptionalField = (typeof LEGAL_ENTITY_OPTIONAL_FIELDS)[number];

/**
 * A person's GitHub login as the API accepts it, and as GitHub spells
 * usernames: letters, digits and single hyphens, never a hyphen first or
 * last, at most 39 characters (GitHub Docs, "Username considerations for
 * external authentication"). The same expression as the API's, so the form
 * refuses what the API would; the length has its own check for its own
 * message.
 */
export const GITHUB_LOGIN_PATTERN = /^[A-Za-z0-9](?:-?[A-Za-z0-9]){0,38}$/;
export const GITHUB_LOGIN_MAX_LENGTH = 39;

/**
 * An allowed e-mail domain as the API accepts it: a lower-case DNS name of at
 * most 253 characters, labels of 1 to 63 letters, digits and inner hyphens,
 * without the "@". The same expression as the API's, so the form refuses what
 * the API would; at most 20 domains, as the API allows.
 */
export const EMAIL_DOMAIN_PATTERN =
  /^(?=.{1,253}$)(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$/;
export const EMAIL_DOMAINS_MAX = 20;

// ── Enums ───────────────────────────────────────────────────────────

/** What a guest's address must meet once the organization lists domains. */
export const GuestEmailPolicySchema = z.enum(["ANY_DOMAIN", "ALLOWED_DOMAINS", "NO_GUESTS"]);
export type GuestEmailPolicy = z.infer<typeof GuestEmailPolicySchema>;
export const GuestEmailPolicy = GuestEmailPolicySchema.enum;

// ── Request Schemas ─────────────────────────────────────────────────

/**
 * Body of both POST /legal-entities and PUT /legal-entities/{legalEntityId}.
 * The update is a full replace: every field is sent on every call, and null
 * clears an optional field. A blank optional value is refused by the backend.
 */
export const legalEntityRequestSchema = z.object({
  shortName: z.string(),
  legalName: z.string(),
  country: z.string(),
  registrationNumber: z.string().nullable(),
  vatNumber: z.string().nullable(),
  street: z.string().nullable(),
  postalCode: z.string().nullable(),
  city: z.string().nullable(),
  governingLaw: z.string().nullable(),
  court: z.string().nullable(),
});

/**
 * Body of PATCH /organizations/{organizationId}/members/{userId}/github-login.
 * The login is stored on that membership only; null removes it.
 */
export const memberGithubLoginRequestSchema = z.object({
  githubLogin: z.string().nullable(),
});

/**
 * Body of PUT /organizations/{organizationId}/members/{userId}.
 * The positions, such as CISO, are stored on that membership only and
 * replace the ones it held; an empty list removes them all. Each position
 * is sent once.
 */
export const organizationMemberUpdateRequestSchema = z.object({
  positions: z.array(MemberPositionSchema).max(MemberPositionSchema.options.length),
});

/**
 * Body of PUT /organizations/{organizationId}/email-policy: the whole rule,
 * which replaces the stored one. An empty list allows every domain.
 */
export const organizationEmailPolicyRequestSchema = z.object({
  allowedDomains: z.array(z.string()).max(EMAIL_DOMAINS_MAX),
  guestPolicy: GuestEmailPolicySchema,
});

// ── Form Schemas ────────────────────────────────────────────────────

const optionalText = (max: number, message: string) => z.string().trim().max(max, message);

const requiredText = (max: number, requiredMessage: string, maxMessage: string) =>
  z.string().trim().min(1, requiredMessage).max(max, maxMessage);

/**
 * Create and edit form of a legal entity. An empty optional field is held as
 * "" here and converted to null by toLegalEntityRequest. Values are checked
 * trimmed, because they are sent trimmed.
 */
export const legalEntityFormSchema = (t: (key: string) => string) =>
  z.object({
    shortName: requiredText(
      LEGAL_ENTITY_LIMITS.shortName,
      t("legalEntities.shortNameRequired"),
      t("legalEntities.shortNameMaxLength")
    ),
    legalName: requiredText(
      LEGAL_ENTITY_LIMITS.legalName,
      t("legalEntities.legalNameRequired"),
      t("legalEntities.legalNameMaxLength")
    ),
    country: requiredText(
      LEGAL_ENTITY_LIMITS.country,
      t("legalEntities.countryRequired"),
      t("legalEntities.countryMaxLength")
    ),
    registrationNumber: optionalText(
      LEGAL_ENTITY_LIMITS.registrationNumber,
      t("legalEntities.registrationNumberMaxLength")
    ),
    vatNumber: optionalText(LEGAL_ENTITY_LIMITS.vatNumber, t("legalEntities.vatNumberMaxLength")),
    street: optionalText(LEGAL_ENTITY_LIMITS.street, t("legalEntities.streetMaxLength")),
    postalCode: optionalText(
      LEGAL_ENTITY_LIMITS.postalCode,
      t("legalEntities.postalCodeMaxLength")
    ),
    city: optionalText(LEGAL_ENTITY_LIMITS.city, t("legalEntities.cityMaxLength")),
    governingLaw: optionalText(
      LEGAL_ENTITY_LIMITS.governingLaw,
      t("legalEntities.governingLawMaxLength")
    ),
    court: optionalText(LEGAL_ENTITY_LIMITS.court, t("legalEntities.courtMaxLength")),
  });

/**
 * GitHub login form of a member. The login is checked trimmed, because it is
 * sent trimmed; an empty one removes the login.
 */
export const memberGithubLoginFormSchema = (t: (key: string) => string) =>
  z.object({
    githubLogin: z
      .string()
      .trim()
      .max(GITHUB_LOGIN_MAX_LENGTH, t("members.githubLoginMaxLength"))
      .refine(
        (value) => value === "" || GITHUB_LOGIN_PATTERN.test(value),
        t("members.githubLoginFormat")
      ),
  });

/**
 * Positions form of a member: any of the fixed positions, none to remove
 * them all. The picker offers only known positions, so there is nothing
 * else to check.
 */
export const memberPositionsFormSchema = z.object({
  positions: z.array(MemberPositionSchema),
});

/**
 * E-mail policy form. The domains are held normalized (lower case, no "@"),
 * because the add field normalizes each one before it joins the list. A
 * restricted guest policy needs at least one domain, as the API requires.
 */
export const emailPolicyFormSchema = (t: (key: string) => string) =>
  z
    .object({
      allowedDomains: z
        .array(z.string().regex(EMAIL_DOMAIN_PATTERN, t("emailPolicy.domainFormat")))
        .max(EMAIL_DOMAINS_MAX, t("emailPolicy.domainsMax"))
        .refine((domains) => new Set(domains).size === domains.length, t("emailPolicy.domainDuplicate")),
      guestPolicy: GuestEmailPolicySchema,
    })
    .refine(
      (policy) =>
        policy.allowedDomains.length > 0 || policy.guestPolicy === GuestEmailPolicy.ANY_DOMAIN,
      { path: ["guestPolicy"], message: t("emailPolicy.guestPolicyNeedsDomains") }
    );

// ── Response Schemas ────────────────────────────────────────────────

/**
 * GET and PUT /organizations/{organizationId}/email-policy: the domains in
 * alphabetical order (empty allows every domain) and the guest policy.
 */
export const organizationEmailPolicySchema = z.object({
  allowedDomains: z.array(z.string()),
  guestPolicy: GuestEmailPolicySchema,
});

/**
 * A row of GET /organizations/{organizationId}/members as Ulak reads it: the
 * shared member with the kind fields, so a picker of people can leave agents
 * out whatever the list holds, the person's GitHub login in this
 * organization (null while none is set) and the positions they hold there
 * (empty while none is set).
 */
export const organizationMemberRowSchema = organizationMemberSchema.extend({
  ...userKindFieldsSchema.shape,
  githubLogin: z.string().nullable(),
  positions: z.array(MemberPositionSchema),
});

/** A row of GET /legal-entities, sorted by short name with case ignored. */
export const legalEntityListItemSchema = z.object({
  id: z.guid(),
  shortName: z.string(),
  legalName: z.string(),
  country: z.string(),
  registrationNumber: z.string().nullable(),
  updatedAt: instantSchema,
});

export const legalEntityDetailSchema = z.object({
  id: z.guid(),
  shortName: z.string(),
  legalName: z.string(),
  country: z.string(),
  registrationNumber: z.string().nullable(),
  vatNumber: z.string().nullable(),
  street: z.string().nullable(),
  postalCode: z.string().nullable(),
  city: z.string().nullable(),
  governingLaw: z.string().nullable(),
  court: z.string().nullable(),
  createdAt: instantSchema,
  updatedAt: instantSchema,
});

// ── Inferred Types ──────────────────────────────────────────────────

export type LegalEntityRequest = z.infer<typeof legalEntityRequestSchema>;
export type LegalEntityFormValues = z.infer<ReturnType<typeof legalEntityFormSchema>>;
export type LegalEntityListItem = z.infer<typeof legalEntityListItemSchema>;
export type LegalEntityDetail = z.infer<typeof legalEntityDetailSchema>;
export type OrganizationMemberRow = z.infer<typeof organizationMemberRowSchema>;
export type MemberGithubLoginRequest = z.infer<typeof memberGithubLoginRequestSchema>;
export type MemberGithubLoginFormValues = z.infer<ReturnType<typeof memberGithubLoginFormSchema>>;
export type OrganizationMemberUpdateRequest = z.infer<typeof organizationMemberUpdateRequestSchema>;
export type MemberPositionsFormValues = z.infer<typeof memberPositionsFormSchema>;
export type OrganizationEmailPolicy = z.infer<typeof organizationEmailPolicySchema>;
export type OrganizationEmailPolicyRequest = z.infer<typeof organizationEmailPolicyRequestSchema>;
export type EmailPolicyFormValues = z.infer<ReturnType<typeof emailPolicyFormSchema>>;
