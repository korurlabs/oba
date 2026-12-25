import { api } from "@/lib/api/client";
import { API_ROUTES } from "@/lib/api-routes";
import type { ApiResponse } from "@oba/shared/schema";
import type { ChatVoiceChannelState, ChatVoiceTokenResponse } from "../schemas";

/**
 * A token to join a voice channel's room, for any reader of the channel.
 * 404 `KAZ_NOT_015` for a channel the reader cannot read, 422 `KAZ_VAL_114`
 * for a text channel, 503 `KAZ_UPS_003` while the media server is not set up.
 */
export async function issueChatVoiceToken(channelId: string) {
  const res = await api.post<ApiResponse<ChatVoiceTokenResponse>>(
    API_ROUTES.chat.voiceToken(channelId)
  );
  return res.data;
}

/** Who is in each voice channel the reader can read; channels nobody is in are left out. */
export async function listChatVoiceParticipants() {
  const res = await api.get<ApiResponse<ChatVoiceChannelState[]>>(
    API_ROUTES.chat.voiceParticipants
  );
  return res.data;
}
