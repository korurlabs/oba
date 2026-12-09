import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";
import { notFound } from "next/navigation";
import { Suspense } from "react";

import { GuardrailDetail } from "@/features/guardrails/components";
import { guardrailTypeOfSegment } from "@/features/guardrails/components/guardrail-links";

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("pages.titles");
  return { title: t("newGuardrail") };
}

/** A new guardrail in the viewer's open draft, started from its type's list. */
export default async function NewGuardrailRoute({ params }: { params: Promise<{ type: string }> }) {
  const type = guardrailTypeOfSegment((await params).type);
  if (type === null) notFound();
  return (
    <Suspense>
      <GuardrailDetail type={type} path={null} />
    </Suspense>
  );
}
