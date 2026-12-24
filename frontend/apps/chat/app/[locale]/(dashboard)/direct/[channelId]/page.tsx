import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";
import { ChatDirectRoute } from "@/features/chat/components/direct/chat-direct-route";

interface DirectPageProps {
  params: Promise<{ locale: string; channelId: string }>;
}

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("chat.direct");
  return { title: t("title") };
}

/** A direct message or group chat of the private space, as a page of its own. */
export default async function DirectPage({ params }: DirectPageProps) {
  const { channelId } = await params;
  return <ChatDirectRoute channelId={channelId} />;
}
