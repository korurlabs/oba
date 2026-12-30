import { z } from "zod";

import { userKindSchema, userStatusSchema } from "@oba/shared/features/users/schema";

import { AccountProviderSchema } from "@/features/accounts/schemas/provider";
import { MemberStatusSchema } from "@/features/members/schemas";

// ── Enum Schemas ───────────────────────────────────────────────────
export const MachineStatusSchema = z.enum(["ACTIVE", "RETIRED"]);
export type MachineStatus = z.infer<typeof MachineStatusSchema>;
export const MachineStatus = MachineStatusSchema.enum;

export const MachineUsageStateSchema = z.enum(["KNOWN", "NO_ACCOUNT", "NO_SNAPSHOT"]);
export type MachineUsageState = z.infer<typeof MachineUsageStateSchema>;
export const MachineUsageState = MachineUsageStateSchema.enum;

// ── Request Schemas ─────────────────────────────────────────────────
/**
 * `POST /machines`: the label the user chose for the machine; `userId` only
 * when an admin registers it for someone else. `t` is the `machines` translator.
 */
export const createMachineCreateRequestSchema = (t: (key: string) => string) =>
  z.object({
    machineName: z.string().trim().min(1, t("form.nameRequired")).max(255, t("form.nameTooLong")),
    userId: z.string().optional(),
  });

/**
 * `POST /machines` for an agent's cloud key: the same body, with the agent
 * always named, because an agent never registers a key for itself.
 */
export const createCloudKeyCreateRequestSchema = (t: (key: string) => string) =>
  createMachineCreateRequestSchema(t).extend({
    userId: z.string().min(1, t("form.agentRequired")),
  });

export const machineQueryRequestSchema = z.object({
  userId: z.string().optional(),
  /** Only machines whose latest account is this one. */
  accountId: z.string().optional(),
  status: MachineStatusSchema.optional(),
});

// ── Response Schemas ────────────────────────────────────────────────
export const machineAccountSchema = z.object({
  id: z.string(),
  provider: AccountProviderSchema,
  accountEmail: z.string().nullish(),
  accountOrganizationUuid: z.string().nullish(),
  accountOrganizationName: z.string().nullish(),
  billingType: z.string().nullish(),
  organizationType: z.string().nullish(),
  seatTier: z.string().nullish(),
});

export const machineTokenSchema = z.object({
  id: z.string(),
  tokenPrefix: z.string(),
  createdAt: z.string(),
  lastUsedAt: z.string().nullish(),
  expiresAt: z.string(),
});

/** One usage window; `usedPercentage` is null once `resetsAt` has passed (`reset`). */
export const machineUsageWindowSchema = z.object({
  /** A decimal such as 23.5; read as a string too, in case the server writes decimals as text. */
  usedPercentage: z.union([z.number(), z.string()]).nullish(),
  resetsAt: z.string(),
  reset: z.boolean(),
});

export const machineUsageSharedSchema = z.object({
  machineId: z.string(),
  machineName: z.string(),
});

export const machineUsageResponseSchema = z.object({
  state: MachineUsageStateSchema,
  capturedAt: z.string().nullish(),
  reportedByMachineId: z.string().nullish(),
  reportedByMachineName: z.string().nullish(),
  sharedWith: z.array(machineUsageSharedSchema),
  fiveHour: machineUsageWindowSchema.nullish(),
  sevenDay: machineUsageWindowSchema.nullish(),
});

export const machineResponseSchema = z.object({
  id: z.string(),
  userId: z.string(),
  /** For an agent's machine this is the agent's name. */
  userDisplayName: z.string().nullish(),
  /**
   * Whether the machine's user is a person or an agent, which every member may
   * read. Optional because an older API leaves it out; the machine is then
   * told apart through the organization's agent list.
   */
  userKind: userKindSchema.optional(),
  /**
   * The user's membership of this organization: ACTIVE or DISABLED, and null
   * once the user is no longer a member. Absent from an API that predates it.
   */
  memberStatus: MemberStatusSchema.nullish(),
  machineName: z.string(),
  claudeCodeVersion: z.string().nullish(),
  account: machineAccountSchema.nullish(),
  status: MachineStatusSchema,
  lastSeenAt: z.string().nullish(),
  token: machineTokenSchema.nullish(),
  usage: machineUsageResponseSchema.nullish(),
  /** Null when the machine's sessions are not the viewer's to read. */
  sessionCount: z.number().nullable(),
  createdAt: z.string(),
  updatedAt: z.string().nullish(),
});

export const machineCreatedResponseSchema = z.object({
  machine: machineResponseSchema,
  token: z.string(),
});

export const machineTokenCreatedResponseSchema = z.object({
  token: z.string(),
  tokenId: z.string(),
  tokenPrefix: z.string(),
  expiresAt: z.string(),
});

/**
 * An agent of the organization as the platform lists it, read only for what
 * Skills needs: its id, which is its user's id, its name, its status and the apps
 * it may open. The apps are plain strings, so an app that Skills does not know
 * cannot break the parse, and a row without them is still read. The platform
 * lists agents apart from the people, and only to an OWNER or ADMIN.
 */
export const machineAgentSchema = z.object({
  id: z.string(),
  name: z.string(),
  status: userStatusSchema,
  apps: z.array(z.string()).optional(),
});

// ── Inferred Types ──────────────────────────────────────────────────
export type CloudKeyCreateRequest = z.infer<ReturnType<typeof createCloudKeyCreateRequestSchema>>;
export type MachineAgent = z.infer<typeof machineAgentSchema>;
export type MachineCreateRequest = z.infer<ReturnType<typeof createMachineCreateRequestSchema>>;
export type MachineQueryRequest = z.infer<typeof machineQueryRequestSchema>;
export type MachineAccount = z.infer<typeof machineAccountSchema>;
export type MachineToken = z.infer<typeof machineTokenSchema>;
export type MachineUsageWindow = z.infer<typeof machineUsageWindowSchema>;
export type MachineUsageShared = z.infer<typeof machineUsageSharedSchema>;
export type MachineUsageResponse = z.infer<typeof machineUsageResponseSchema>;
export type MachineResponse = z.infer<typeof machineResponseSchema>;
export type MachineCreatedResponse = z.infer<typeof machineCreatedResponseSchema>;
export type MachineTokenCreatedResponse = z.infer<typeof machineTokenCreatedResponseSchema>;
