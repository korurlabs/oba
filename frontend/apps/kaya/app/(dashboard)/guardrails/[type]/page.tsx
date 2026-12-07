import type { Metadata } from "next";
import { notFound } from "next/navigation";
import { Suspense } from "react";

import { GuardrailsPage } from "@/features/guardrails/components";
import {
  guardrailsSection,
  guardrailTypeOfSegment,
} from "@/features/guardrails/components/guardrail-links";

type GuardrailsRouteProps = {
  params: Promise<{ type: string }>;
};

/** The type's title, Permissions or Hooks, which the page's heading also shows. */
export async function generateMetadata({ params }: GuardrailsRouteProps): Promise<Metadata> {
  const type = guardrailTypeOfSegment((await params).type);
  return { title: type === null ? "Guardrails" : guardrailsSection(type).title };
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
