import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";
import type { SearchParams } from "nuqs/server";
import { redirect } from "@oba/shared/libs/i18n/navigation";
import { ChatRoutePage, isChatDirectConversation, loadChatRoute } from "@/features/chat/components/chat-route-page";
import {
  CHAT_CHANNEL_CONTENT_PARAMS,
  chatChannelPath,
  chatRouteHref,
  firstReadableChatChannel,
  LEGACY_CHANNEL_ID_PARAM,
} from "@/features/chat/lib/chat-route";
import { chatDirectPath } from "@/features/chat/lib/chat-space";

interface ChatsPageProps {
  params: Promise<{ locale: string }>;
  searchParams: Promise<SearchParams>;
}

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("chat.channel");
  return { title: t("title") };
}

/**
 * The chat without a channel in its URL. It redirects, so every chat URL
 * names its channel:
 *
 * - an old link (`?channelId=<id>`, from a notification, a bookmark or a
 *   message) to the URL of the channel it names, with the rest of its query
 *   (`jump`, `thread`, `threadMessage`, a search) kept;
 * - an old link that names a direct message or group chat, as a notification
 *   about a mention there does, to the page of that conversation;
 * - otherwise, or when the reader cannot read that channel, to the reader's
 *   default channel: the first GENERAL text channel in the shared order,
 *   one of a space they are on first.
 *   What pointed into another channel is dropped.
 *
 * Without a readable channel, or when the channel list is unknown on the
 * server, it renders the chat view, which shows the empty state or picks the
 * channel from the list it fetches.
 */
export default async function ChatsPage({ params, searchParams }: ChatsPageProps) {
  const [{ locale }, query] = await Promise.all([params, searchParams]);
  const { channels } = await loadChatRoute();

  if (channels) {
    const legacyValue = query[LEGACY_CHANNEL_ID_PARAM];
    const legacyId = typeof legacyValue === "string" ? legacyValue : undefined;
    const named = legacyId ? channels.find((channel) => channel.id === legacyId) : undefined;
    if (legacyId && !named && (await isChatDirectConversation(legacyId))) {
      redirect({ href: chatRouteHref(chatDirectPath(legacyId), query, [LEGACY_CHANNEL_ID_PARAM]), locale });
    }
    const target = named ?? firstReadableChatChannel(channels);
    if (target) {
      const drop = named
        ? [LEGACY_CHANNEL_ID_PARAM]
        : [LEGACY_CHANNEL_ID_PARAM, ...CHAT_CHANNEL_CONTENT_PARAMS];
      redirect({ href: chatRouteHref(chatChannelPath(target), query, drop), locale });
    }
  }

  return <ChatRoutePage />;
}
