import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";
import { notFound } from "next/navigation";
import { Suspense } from "react";

import { GuardrailsPage } from "@/features/guardrails/components";
import { guardrailTypeOfSegment } from "@/features/guardrails/components/guardrail-links";

type GuardrailsRouteProps = {
  params: Promise<{ type: string }>;
};

/** The type's title, Permissions or Hooks, which the page's heading also shows. */
export async function generateMetadata({ params }: GuardrailsRouteProps): Promise<Metadata> {
  const type = guardrailTypeOfSegment((await params).type);
  const t = await getTranslations("pages.titles");
  const key = type === "PERMISSION" ? "permissions" : type === "HOOK" ? "hooks" : "guardrails";
  return { title: t(key) };
}

/** The permission or hook guardrails of a repository or pack; the scope lives in the URL. */
export default async function GuardrailsRoute({ params }: GuardrailsRouteProps) {
  const type = guardrailTypeOfSegment((await params).type);
  if (type === null) notFound();
  return (
    <Suspense>
      <GuardrailsPage type={type} />
    </Suspense>
  );
}
