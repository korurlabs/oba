import { z } from "zod";
import { instantSchema } from "@oba/shared/lib/date-schemas";

// ── Response Schemas ────────────────────────────────────────────────

/** What a browser needs to join a voice channel's room once; an open call outlives `expiresAt`. */
export const chatVoiceTokenResponseSchema = z.object({
  /** WebSocket address of the media server. */
  serverUrl: z.string(),
  roomName: z.string(),
  token: z.string(),
  expiresAt: instantSchema,
});

/** A user connected to a voice channel. The server knows no avatars, so names give the initials. */
export const chatVoiceParticipantSchema = z.object({
  userId: z.string(),
  firstName: z.string().nullable(),
  lastName: z.string().nullable(),
  joinedAt: instantSchema,
});

/** Who is connected to one voice channel, in join order. Channels nobody is in are not listed. */
export const chatVoiceChannelStateSchema = z.object({
  channelId: z.string(),
  participants: z.array(chatVoiceParticipantSchema),
});

// ── Realtime Signal Schemas ─────────────────────────────────────────

/**
 * The full list of who is in one voice channel, after every join or leave.
 * It carries ids only: names come from what the client already holds. A
 * public channel's signal goes to the organization topic, a private
 * channel's to the own queue of each user on its member list.
 */
export const chatVoiceStateSignalSchema = z.object({
  type: z.literal("VOICE_STATE"),
  channelId: z.string(),
  participants: z.array(
    z.object({
      userId: z.string(),
      joinedAt: instantSchema,
    })
  ),
});

// ── Inferred Types ──────────────────────────────────────────────────

export type ChatVoiceTokenResponse = z.infer<typeof chatVoiceTokenResponseSchema>;
export type ChatVoiceParticipant = z.infer<typeof chatVoiceParticipantSchema>;
export type ChatVoiceChannelState = z.infer<typeof chatVoiceChannelStateSchema>;
export type ChatVoiceStateSignal = z.infer<typeof chatVoiceStateSignalSchema>;
