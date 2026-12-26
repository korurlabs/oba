import { redirect as externalRedirect } from "next/navigation";
import { getTranslations } from "next-intl/server";
import type { SearchParams } from "nuqs/server";
import { appUrl } from "@oba/shared/constants/apps";
import { redirect } from "@oba/shared/libs/i18n/navigation";
import { Button } from "@oba/ui/sky/button";
import { loadChatRoute } from "@/features/chat/components/chat-route-page";
import {
  chatChannelPath,
  chatRouteHref,
  CHATS_PATH,
  LEGACY_CHANNEL_ID_PARAM,
} from "@/features/chat/lib/chat-route";
import { ChatChannelPurpose } from "@/features/chat/schemas";

interface ChatsPageProps {
  params: Promise<{ locale: string }>;
  searchParams: Promise<SearchParams>;
}

/**
 * A link that names a channel by its ID, as notifications do for every
 * channel. The updates and pull requests channels open at their own path in
 * Kazan, with the message or thread the link points to; any other ID belongs
 * to the Chat app. When the channel list cannot be loaded the reader is asked
 * to try again, because Chat would open an unrelated channel for one of
 * Kazan's own.
 */
export default async function ChatsPage({ params, searchParams }: ChatsPageProps) {
  const [{ locale }, query] = await Promise.all([params, searchParams]);
  const { channels, canFetch } = await loadChatRoute();

  if (canFetch && !channels) {
    const t = await getTranslations("chat.channels");
    return (
      <div role="alert" className="flex flex-col items-center gap-4 p-6 text-center text-sm">
        <p>{t("loadError")}</p>
        <Button asChild variant="outline">
          {/* A full load, so the server asks for the channels again. */}
          <a href={chatRouteHref(CHATS_PATH, query)}>{t("retry")}</a>
        </Button>
      </div>
    );
  }

  const channel = channels?.find((candidate) => candidate.id === query[LEGACY_CHANNEL_ID_PARAM]);
  if (channel && channel.purpose !== ChatChannelPurpose.GENERAL) {
    redirect({ href: chatRouteHref(chatChannelPath(channel), query, [LEGACY_CHANNEL_ID_PARAM]), locale });
  }
  externalRedirect(`${appUrl("chat")}${chatRouteHref(CHATS_PATH, query)}`);
}
