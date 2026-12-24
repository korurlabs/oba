import { mock } from "bun:test";
import { QueryClientProvider } from "@tanstack/react-query";
import { NextIntlClientProvider } from "next-intl";
import { NuqsTestingAdapter } from "nuqs/adapters/testing";
import type { ReactElement } from "react";
import shared from "@oba/shared/locales/en.json";
import { makeQueryClient } from "@oba/shared/providers/query-client";
import { renderLive, type Handle, type Screen } from "@oba/shared/testing/live-render";
import en from "@/locales/en.json";

const actualOrganization = {
  ...(await import("@oba/shared/features/organizations/hooks/use-organization-id")),
};
mock.module("@oba/shared/features/organizations/hooks/use-organization-id", () => ({
  ...actualOrganization,
  useOrganizationId: () => "org-1",
}));

/**
 * Renders a part of Mail on the sample mail, with the real hooks, texts and
 * URL state; only the session's organization is a stand-in.
 */
export async function renderMail(element: ReactElement, searchParams = ""): Promise<Screen> {
  const screen = await renderLive(
    <NextIntlClientProvider locale="en" messages={{ ...shared, ...en }} timeZone="Europe/Istanbul">
      <NuqsTestingAdapter searchParams={searchParams} hasMemory>
        <QueryClientProvider client={makeQueryClient()}>{element}</QueryClientProvider>
      </NuqsTestingAdapter>
    </NextIntlClientProvider>
  );
  await screen.settle();
  return screen;
}

/** The only button whose text or label contains the words. */
export function button(screen: Screen, words: string): Handle {
  const found = screen
    .byTag("button")
    .filter((handle) => handle.text.includes(words) || handle.attribute("aria-label") === words);
  const [handle] = found;
  if (!handle || found.length > 1) throw new Error(`Found ${found.length} buttons "${words}"`);
  return handle;
}

export async function press(screen: Screen, words: string): Promise<void> {
  await button(screen, words).click();
  await screen.settle();
}
