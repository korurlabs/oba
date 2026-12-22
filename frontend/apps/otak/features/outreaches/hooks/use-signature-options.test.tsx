import { afterAll, afterEach, describe, expect, mock, test } from "bun:test";
import { useState } from "react";
import { NextIntlClientProvider } from "next-intl";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, renderLive } from "@oba/shared/testing/live-render";
import en from "@/locales/en.json";
import type {
  DocumentLanguage,
  DocumentTemplateQueryRequest,
} from "@oba/shared/features/document-templates/schemas";

// The template API and the organization are stand-ins; React Query, the hook
// and the option building are real.
const asked: DocumentTemplateQueryRequest[] = [];
const actualApi = { ...(await import("@oba/shared/features/document-templates/api")) };
mock.module("@oba/shared/features/document-templates/api", () => ({
  ...actualApi,
  listDocumentTemplates: async (params: DocumentTemplateQueryRequest) => {
    asked.push(params);
    const language = params.language ?? "NL";
    return {
      success: true,
      message: "ok",
      data: [
        {
          id: `signature-${language}`,
          name: `Signature ${language}`,
          type: "SIGNATURE",
          language,
          legalEntityId: null,
          legalEntityShortName: null,
          ready: true,
          updatedAt: "2026-11-30T09:00:00Z",
        },
      ],
    };
  },
}));
mock.module("@oba/shared/features/organizations/hooks/use-organization-id", () => ({
  useOrganizationId: () => "organization-1",
}));

const { useSignatureOptions } = await import("./use-signature-options");

function SignatureProbe() {
  const [language, setLanguage] = useState<DocumentLanguage>("NL");
  const signatures = useSignatureOptions(language);
  return (
    <div>
      <button type="button" onClick={() => setLanguage("TR")}>
        Turkish
      </button>
      <p>Options: {signatures.options.map((option) => option.label).join(", ")}</p>
    </div>
  );
}

async function renderProbe() {
  return renderLive(
    <QueryClientProvider client={new QueryClient()}>
      <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
        <SignatureProbe />
      </NextIntlClientProvider>
    </QueryClientProvider>
  );
}

afterEach(() => {
  asked.length = 0;
});
afterAll(cleanup);

describe("useSignatureOptions", () => {
  test("lists the signatures of the mail's language, and those of the new one after a change", async () => {
    const screen = await renderProbe();
    await screen.settle();
    expect(screen.text()).toContain("Options: Signature NL");

    await screen.byText("Turkish")?.click();
    await screen.settle();

    expect(screen.text()).toContain("Options: Signature TR");
    expect(asked).toEqual([
      { type: "SIGNATURE", language: "NL", page: 1, amount: 50 },
      { type: "SIGNATURE", language: "TR", page: 1, amount: 50 },
    ]);
    await screen.unmount();
  });
});
