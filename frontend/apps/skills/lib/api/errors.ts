import { isAxiosError } from "axios";

import { SessionUnavailableError } from "@/lib/auth/session-token";
import type { ApiResponse } from "@/types/api";

/** Error codes the client reacts to by name. */
export const ERROR_CODES = {
  /** No valid token: sign in again. */
  UNAUTHENTICATED: "GEN_AUT_001",
  /** The user's account is disabled. */
  USER_DISABLED: "GEN_SEC_002",
  /** Skills' own tenant check: the membership or its organization is disabled. */
  SKILLS_MEMBERSHIP_DISABLED: "SKL_SEC_002",
  /**
   * The platform's organization check: the user holds no active membership in
   * the organization asked for, or that organization does not exist.
   */
  NOT_MEMBER: "ORG_SEC_001",
  /** The platform's membership of the user in the organization is disabled. */
  MEMBERSHIP_DISABLED: "ORG_SEC_002",
  /** The platform's organization is disabled. */
  ORGANIZATION_DISABLED: "ORG_SEC_005",
  /** The organization asked for does not exist on the platform. */
  ORGANIZATION_NOT_FOUND: "ORG_NOT_001",
  /** The user holds no membership in the organization asked for. */
  MEMBERSHIP_NOT_FOUND: "ORG_NOT_002",
  /** No such resource in this organization, or one of another organization. */
  NOT_FOUND: "SKL_NF_001",
  /** The user is a member of the organization, but holds no grant of Skills there. */
  APP_ACCESS_DENIED: "APP_SEC_001",
} as const;

/**
 * A failure that came without a message of the server's: Skills answered without
 * one (`noMessage`), did not answer at all (`unreachable`), or the session
 * could not be read before the call (`session`).
 */
export type SkillsFailure = "noMessage" | "unreachable" | "session";

/** A refused or failed call to Skills' API: the HTTP status, the error code and its values. */
export class SkillsApiError extends Error {
  readonly status: number | null;
  readonly code: string | null;
  readonly errorValues: Readonly<Record<string, unknown>>;
  /**
   * Set when the server sent no message of its own. The message then holds only
   * the technical detail, and `errorMessage` words the failure for a person.
   */
  readonly failure: SkillsFailure | null;

  constructor(
    message: string,
    status: number | null,
    code: string | null,
    errorValues: Readonly<Record<string, unknown>> = {},
    failure: SkillsFailure | null = null
  ) {
    super(message);
    this.name = "SkillsApiError";
    this.status = status;
    this.code = code;
    this.errorValues = errorValues;
    this.failure = failure;
  }

  /**
   * Whether the refusal means the user may no longer open the organization:
   * the membership is gone or disabled, the organization is unknown or
   * disabled (403), or either is gone (404). The organization check of every
   * call answers `ORG_SEC_001` and `ORG_SEC_005`; the other codes come from
   * services that check the membership themselves.
   */
  get isNotMember(): boolean {
    if (this.status === 403) {
      return (
        this.code === ERROR_CODES.SKILLS_MEMBERSHIP_DISABLED ||
        this.code === ERROR_CODES.NOT_MEMBER ||
        this.code === ERROR_CODES.MEMBERSHIP_DISABLED ||
        this.code === ERROR_CODES.ORGANIZATION_DISABLED
      );
    }
    if (this.status === 404) {
      return (
        this.code === ERROR_CODES.ORGANIZATION_NOT_FOUND ||
        this.code === ERROR_CODES.MEMBERSHIP_NOT_FOUND
      );
    }
    return false;
  }
}

/**
 * Turns what axios rejected with into a SkillsApiError: the envelope's error
 * when the server answered with one, else the status, else the network
 * failure's own message. The words a person reads are made when the error is
 * shown, so a failure without a server message only records which it is.
 */
export function toSkillsApiError(error: unknown): SkillsApiError {
  if (error instanceof SkillsApiError) {
    return error;
  }
  if (error instanceof SessionUnavailableError) {
    return new SkillsApiError(error.message, null, null, {}, "session");
  }
  if (isAxiosError<ApiResponse<unknown>>(error)) {
    const status = error.response?.status ?? null;
    const body = error.response?.data?.error;
    if (body !== undefined && body !== null) {
      const message = body.message ?? null;
      return new SkillsApiError(
        message ?? `HTTP ${status} ${body.code}`,
        status,
        body.code,
        body.errorValues ?? {},
        message === null ? "noMessage" : null
      );
    }
    if (status !== null) {
      return new SkillsApiError(`HTTP ${status}`, status, null, {}, "noMessage");
    }
    return new SkillsApiError(error.message, null, null, {}, "unreachable");
  }
  return new SkillsApiError(error instanceof Error ? error.message : String(error), null, null);
}
