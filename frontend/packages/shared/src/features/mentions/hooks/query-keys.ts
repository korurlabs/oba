import type { MentionEntityType, MentionKey, MentionTargetParams } from "../schemas";

/**
 * Query keys of the mentions. Every key names the organization, so that a
 * switch never shows the items of the previous one. This file stays free of
 * "use client", so that a server component can prefetch under the same keys.
 */
export const MENTION_KEYS = {
  all: ["mentions"] as const,
  mentionedIn: (organizationId: string, type: MentionEntityType, id: string) =>
    [...MENTION_KEYS.all, "mentioned-in", organizationId, type, id] as const,
  targets: (organizationId: string, params: MentionTargetParams) =>
    [...MENTION_KEYS.all, "targets", organizationId, params] as const,
  /** Prefix of every resolve query of one organization. */
  resolveAll: (organizationId: string) => [...MENTION_KEYS.all, "resolve", organizationId] as const,
  resolve: (organizationId: string, items: readonly MentionKey[]) =>
    [...MENTION_KEYS.resolveAll(organizationId), items] as const,
  /** How often the server refused to resolve; outside `resolve`, so it is no answer itself. */
  resolveRefusals: (organizationId: string) =>
    [...MENTION_KEYS.all, "resolve-refusals", organizationId] as const,
};
