import type { Metadata } from "next";
import { notFound } from "next/navigation";
import { Suspense } from "react";

import { GuardrailDetail } from "@/features/guardrails/components";
import { guardrailTypeOfSegment } from "@/features/guardrails/components/guardrail-links";

export const metadata: Metadata = {
  title: "New guardrail",
};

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
