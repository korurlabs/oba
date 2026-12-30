import type { useTranslations } from "next-intl";

import { SkillsApiError } from "./errors";

/** The translator of the `apiErrors` messages, the words of {@link describeError}. */
export type ApiErrorTranslator = ReturnType<typeof useTranslations<"apiErrors">>;

/**
 * Plain words for the refusals a person can cause from a form or a button,
 * keyed by error code in `apiErrors.refusals`; null for a code not listed,
 * which falls back to the server's message.
 */
function refusal(t: ApiErrorTranslator, code: string | null): string | null {
  return code !== null && t.has(`refusals.${code}`) ? t(`refusals.${code}`) : null;
}

/**
 * The config rules whose server message names a path or target rather than
 * the reason (`errorValues.violations[].rule` of SKL_CFG_001, SKL_CFG_003,
 * SKL_CFG_027, SKL_CFG_031 and SKL_CFG_034), in `apiErrors.violationRules`.
 * Other rules keep the server's message.
 */
function violationRule(t: ApiErrorTranslator, rule: unknown): string | null {
  return typeof rule === "string" && rule !== "" && t.has(`violationRules.${rule}`)
    ? t(`violationRules.${rule}`)
    : null;
}

function asSentence(text: string): string {
  return /[.!?]$/.test(text) ? text : `${text}.`;
}

/** One violation of a refused configuration as "path: reason". */
function violationText(t: ApiErrorTranslator, value: unknown): string | null {
  if (typeof value !== "object" || value === null) return null;
  const { path, rule, message } = value as Record<string, unknown>;
  const reason =
    violationRule(t, rule) ||
    (typeof message === "string" && message !== "" ? message : null) ||
    (typeof rule === "string" && rule !== "" ? rule : null);
  if (reason === null) return null;
  const sentence = asSentence(reason);
  return typeof path === "string" && path !== "" ? `${path}: ${sentence}` : sentence;
}

/** What a too-large seed exceeded, from the limit and count the server sent. */
function seedLimitText(
  t: ApiErrorTranslator,
  values: Readonly<Record<string, unknown>>
): string | null {
  const { limitFiles, fileCount, limitBytes, contentBytes } = values;
  // The counts are passed as text, so they read as the server sent them, without separators.
  if (typeof limitFiles === "number" && typeof fileCount === "number") {
    return t("seedFiles", { count: String(fileCount), limit: String(limitFiles) });
  }
  if (typeof limitBytes === "number" && typeof contentBytes === "number") {
    return t("seedBytes", { count: String(contentBytes), limit: String(limitBytes) });
  }
  return null;
}

/**
 * One rebase conflict as "path: your edits changed it, the current version
 * deleted it." A CLI proposal reports a null side of the change for a path it left
 * as the release delivered it.
 */
function conflictText(t: ApiErrorTranslator, value: unknown): string | null {
  if (typeof value !== "object" || value === null) return null;
  const { path, draftChange, currentChange } = value as Record<string, unknown>;
  if (typeof path !== "string" || path === "") return null;
  // How the path changed on each side (`FileChange`); any other value reads as the `other` case.
  return t("conflict", {
    path,
    draft: typeof draftChange === "string" ? draftChange : "other",
    current: typeof currentChange === "string" ? currentChange : "other",
  });
}

/** Why a reviewer was refused (403 SKL_CFG_004, `errorValues.reason` and `requiredRole`). */
function reviewRefusalText(
  t: ApiErrorTranslator,
  values: Readonly<Record<string, unknown>>
): string {
  if (values.reason === "PROPOSER") {
    return t("review.proposer");
  }
  if (values.reason === "ROLE") {
    return values.requiredRole === "OWNER" ? t("review.ownerOnly") : t("review.adminOnly");
  }
  return t("refusals.SKL_CFG_004");
}

/** The paths of each owner a too-wide proposal named (SKL_CFG_019, `errorValues.owners`). */
function proposalOwnersText(t: ApiErrorTranslator, owners: unknown): string | null {
  if (typeof owners !== "object" || owners === null) return null;
  const groups = Object.values(owners as Record<string, unknown>)
    .filter((paths): paths is unknown[] => Array.isArray(paths))
    .map((paths) => paths.filter((entry): entry is string => typeof entry === "string").join(", "))
    .filter((group) => group !== "");
  return groups.length > 1 ? t("proposeEachGroup", { groups: groups.join("; ") }) : null;
}

/** The sentence to show a person for a failed call. */
export function describeError(t: ApiErrorTranslator, error: unknown): string {
  if (!(error instanceof SkillsApiError)) {
    return errorMessage(t, error);
  }
  if (error.code === "GEN_VAL_001") {
    const details = Object.values(error.errorValues).filter(
      (value): value is string => typeof value === "string"
    );
    return [t("refusals.GEN_VAL_001"), ...details].join(" ");
  }
  if (error.code === "GEN_SEC_002" && error.errorValues.proposedBy !== undefined) {
    return t("draftOfAnother");
  }
  if (error.code === "GEN_SEC_003" && error.errorValues.requiredRole === undefined) {
    return error.errorValues.userId !== undefined ? t("selfOnly") : t("refusals.GEN_SEC_003");
  }
  if (error.code === "SKL_CFG_026") {
    const reason = error.errorValues.rootPath;
    return typeof reason === "string" && reason !== ""
      ? `${t("refusals.SKL_CFG_026")} ${asSentence(reason)}`
      : t("refusals.SKL_CFG_026");
  }
  if (
    error.code === "SKL_CFG_001" ||
    error.code === "SKL_CFG_003" ||
    error.code === "SKL_CFG_031" ||
    error.code === "SKL_CFG_034"
  ) {
    const violations = error.errorValues.violations;
    const details = (Array.isArray(violations) ? violations : [])
      .map((value) => violationText(t, value))
      .filter((text): text is string => text !== null);
    return [t(`refusals.${error.code}`), ...details].join(" ");
  }
  if (error.code === "SKL_CFG_002") {
    const conflicts = error.errorValues.conflicts;
    const details = (Array.isArray(conflicts) ? conflicts : [])
      .map((value) => conflictText(t, value))
      .filter((text): text is string => text !== null);
    return details.length > 0
      ? [t("refusals.SKL_CFG_002"), t("conflictsIntro"), ...details].join(" ")
      : t("refusals.SKL_CFG_002");
  }
  if (error.code === "SKL_CFG_004") {
    return reviewRefusalText(t, error.errorValues);
  }
  if (error.code === "SKL_CFG_019") {
    const groups = proposalOwnersText(t, error.errorValues.owners);
    return groups === null ? t("refusals.SKL_CFG_019") : `${t("refusals.SKL_CFG_019")} ${groups}`;
  }
  if (error.code === "SKL_CFG_027" || error.code === "SKL_CFG_028") {
    // A file that parsed but breaks a delivery rule comes back with the
    // broken rules; naming them tells the person more than the parse headline.
    const violations = error.errorValues.violations;
    const details = (Array.isArray(violations) ? violations : [])
      .map((value) => violationText(t, value))
      .filter((text): text is string => text !== null);
    if (details.length > 0) {
      return [t("refusals.SKL_CFG_001"), ...details].join(" ");
    }
    const path = error.errorValues.path;
    const reason = error.errorValues.reason;
    const where = typeof path === "string" && path !== "" ? `${path}: ` : "";
    return typeof reason === "string" && reason !== ""
      ? `${t(`refusals.${error.code}`)} ${where}${reason}.`
      : t(`refusals.${error.code}`);
  }
  if (error.code === "SKL_CFG_009") {
    const missing = error.errorValues.missing;
    return Array.isArray(missing) && missing.length > 0
      ? `${t("refusals.SKL_CFG_009")} ${t("missingFiles", { count: missing.length, n: String(missing.length) })}`
      : t("refusals.SKL_CFG_009");
  }
  if (error.code === "SKL_CFG_011") {
    const limit = seedLimitText(t, error.errorValues);
    return limit === null ? t("refusals.SKL_CFG_011") : `${t("refusals.SKL_CFG_011")} ${limit}`;
  }
  return refusal(t, error.code) ?? errorMessage(t, error);
}

/**
 * The failure's own message: the server's words, or Skills' when the server
 * sent none, the network failed or the session could not be read. Unlike
 * {@link describeError} it does not replace a server message by the plain
 * words of its code.
 */
export function errorMessage(t: ApiErrorTranslator, error: unknown): string {
  if (!(error instanceof SkillsApiError)) {
    return error instanceof Error ? error.message : String(error);
  }
  switch (error.failure) {
    case "noMessage":
      if (error.code === null) return t("answered", { status: String(error.status) });
      return error.status === null
        ? t("answeredWithoutStatus", { code: error.code })
        : t("answeredWithCode", { status: String(error.status), code: error.code });
    case "unreachable":
      return t("unreachable", { reason: error.message });
    case "session":
      return t("sessionUnavailable");
    default:
      return error.message;
  }
}
