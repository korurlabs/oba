import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";

import { AccountDetail } from "@/features/accounts/components";

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("pages.titles");
  return { title: t("account") };
}

/** One account: its subscription, users, usage and machines. */
export default async function AccountRoute({ params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  return <AccountDetail accountId={id} />;
}
