import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";
import { Suspense } from "react";

import { AccountsPage } from "@/features/accounts/components";

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("pages.titles");
  return { title: t("accounts") };
}

/** The organization's accounts with their usage; `?userId=` lives in the URL. */
export default function AccountsRoute() {
  return (
    <Suspense>
      <AccountsPage />
    </Suspense>
  );
}
