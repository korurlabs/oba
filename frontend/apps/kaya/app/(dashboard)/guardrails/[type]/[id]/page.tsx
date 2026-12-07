import type { Metadata } from "next";
import { notFound } from "next/navigation";
import { Suspense } from "react";

import { GuardrailDetail } from "@/features/guardrails/components";
import { guardrailTypeOfSegment } from "@/features/guardrails/components/guardrail-links";
import { pathOfSegment } from "@/features/rules/components/rule-links";

export const metadata: Metadata = {
  title: "Guardrail",
};

type GuardrailRouteProps = {
  params: Promise<{ type: string; id: string }>;
};

/** One guardrail of a scope, addressed by its type's list and its repository path. */
export default async function GuardrailRoute({ params }: GuardrailRouteProps) {
  const { type: segment, id } = await params;
  const type = guardrailTypeOfSegment(segment);
  const path = pathOfSegment(id);
  if (type === null || path === null) notFound();
  return (
    <Suspense>
      <GuardrailDetail type={type} path={path} />
    </Suspense>
  );
}
