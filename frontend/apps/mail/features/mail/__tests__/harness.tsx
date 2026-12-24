import { mock } from "bun:test";
import { QueryClientProvider } from "@tanstack/react-query";
import { NextIntlClientProvider } from "next-intl";
import { NuqsTestingAdapter } from "nuqs/adapters/testing";
import {
  createContext,
  useContext,
  useState,
  useSyncExternalStore,
  type ReactElement,
  type ReactNode,
} from "react";
import shared from "@oba/shared/locales/en.json";
import { RuntimeConfigProvider } from "@oba/shared/providers";
import { makeQueryClient } from "@oba/shared/providers/query-client";
import { cleanup, renderLive, type Handle, type Screen } from "@oba/shared/testing/live-render";
import en from "@/locales/en.json";
import type { MailView as View } from "../schemas";
import { extraEvents } from "@/features/calendar/__tests__/sample-events";
import { resetMails } from "./mail-store";
import { connectFakeApi, resetFakeApi } from "./fake-api";

const actualOrganization = {
  ...(await import("@oba/shared/features/organizations/hooks/use-organization-id")),
};
const OrganizationContext = createContext("org-1");
mock.module("@oba/shared/features/organizations/hooks/use-organization-id", () => ({
  ...actualOrganization,
  useOrganizationId: () => useContext(OrganizationContext),
}));

const SESSION = { user: { defaultOrganizationId: "org-1" } };
/** Who the browser's session belongs to; null when it is lost. */
let signedInUser: string | null = "u-1";
const sessionReaders = new Set<() => void>();
const actualNextAuth = { ...(await import("next-auth/react")) };
mock.module("next-auth/react", () => ({
  ...actualNextAuth,
  getSession: async () => null,
  useSession: () => {
    const user = useSyncExternalStore(
      (reader) => {
        sessionReaders.add(reader);
        return () => sessionReaders.delete(reader);
      },
      () => signedInUser
    );
    return user ? { data: { sub: user }, status: "authenticated" } : { data: null };
  },
}));

/** The person the next page is loaded for. */
export function nextUser(userId: string): void {
  signedInUser = userId;
}

/** Another person signs in to this browser, as in a second window. */
export async function signInAs(screen: Screen, userId: string | null): Promise<void> {
  await screen.act(() => {
    signedInUser = userId;
    for (const reader of sessionReaders) reader();
  });
  await screen.settle();
}

const actualSession = { ...(await import("@oba/shared/libs/auth/client-session")) };
mock.module("@oba/shared/libs/auth/client-session", () => ({
  ...actualSession,
  getClientSession: async () => SESSION,
}));
// A request without a page, as the server's prefetch, reads the session here.
const actualAuth = { ...(await import("@oba/shared/libs/auth")) };
mock.module("@oba/shared/libs/auth", () => ({ ...actualAuth, auth: async () => SESSION }));
connectFakeApi();

const APPS = ["kazan", "kaya", "kalkan", "otak", "drive", "mail", "ulak", "account"] as const;
const origin = (app: string) => `https://${app}.example.test`;
const CONFIG = {
  apiBaseUrl: origin("api"),
  baseUrl: origin("mail"),
  appUrls: Object.fromEntries(APPS.map((app) => [app, origin(app)])) as Record<
    (typeof APPS)[number],
    string
  >,
};

/** A message the user saw, with the action it offered. */
type Toast = { id?: string; text: string; action?: { label: string; onClick: () => void } };
export const toasts: Toast[] = [];

const actualSonner = { ...(await import("sonner")) };
const dismiss = (id?: string) => {
  if (id === undefined) toasts.length = 0;
  const index = toasts.findIndex((toast) => toast.id === id);
  if (index > -1) toasts.splice(index, 1);
};
const record = (text: string, options?: Omit<Toast, "text">) => {
  if (options?.id) dismiss(options.id);
  toasts.push({ id: options?.id, text, action: options?.action });
};
mock.module("sonner", () => ({
  ...actualSonner,
  toast: { success: record, error: record, info: record, dismiss },
}));

const { PageUserProvider } = await import("../hooks/use-mail-owner");
const { UnsentProvider } = await import("../hooks/use-unsent");
const { MailView } = await import("../components/mail-view");
const { useMailParams } = await import("../hooks/use-mail-params");

/** What the browser tab keeps over a new load of the page. */
const tabStorage = new Map<string, string>();
Object.assign(globalThis, {
  sessionStorage: {
    getItem: (key: string) => tabStorage.get(key) ?? null,
    setItem: (key: string, value: string) => void tabStorage.set(key, value),
    removeItem: (key: string) => void tabStorage.delete(key),
  },
});
export const tabHolds = (text: string) => [...tabStorage.values()].join().includes(text);

const leaveListeners = new Set<() => void>();
/** The test's document sends no events, so the page's wish to know of its end is caught here. */
function CatchPageHide({ children }: { children: ReactNode }) {
  Object.assign(window, {
    addEventListener: (type: string, listener: () => void) =>
      void (type === "pagehide" && leaveListeners.add(listener)),
    removeEventListener: (_: string, listener: () => void) => void leaveListeners.delete(listener),
  });
  return children;
}

/** The browser leaves the page, as it does for a sign-in; the test then renders it again. */
export async function leavePage(): Promise<void> {
  for (const listener of leaveListeners) listener();
  leaveListeners.clear();
  await cleanup();
}

/** Two pages of the app, of which one is open; "Go to" opens the other as a new page. */
export function TwoPages({ views }: { views: readonly [View, View] }) {
  const [index, setIndex] = useState(0);
  const [view, other] = index === 0 ? views : [views[1], views[0]];
  return (
    <>
      <button type="button" onClick={() => setIndex(1 - index)}>{`Go to ${other}`}</button>
      <MailView key={view} view={view} />
    </>
  );
}

/** The drafts with the menu's "New mail" beside them. */
export function DraftsWithNewMail() {
  const [, setParams] = useMailParams();
  return (
    <>
      <button type="button" onClick={() => void setParams({ mail: null, compose: "new" })}>
        New mail
      </button>
      <MailView view="drafts" />
    </>
  );
}

/** One page that stays open while "Switch to" changes the organization, as the switcher does. */
export function TwoOrganizations({ children }: { children: ReactNode }) {
  const [organization, setOrganization] = useState("org-1");
  const other = organization === "org-1" ? "org-2" : "org-1";
  return (
    <OrganizationContext value={organization}>
      <button type="button" onClick={() => setOrganization(other)}>{`Switch to ${other}`}</button>
      {children}
    </OrganizationContext>
  );
}

/** Takes back what a test left behind; every test file runs it after each test. */
export async function restore(): Promise<void> {
  await cleanup();
  leaveListeners.clear();
  tabStorage.clear();
  toasts.length = 0;
  signedInUser = "u-1";
  resetMails();
  extraEvents.length = 0;
  resetFakeApi();
}

/**
 * Renders a part of Mail on the sample mail, with the real hooks, texts and
 * URL state; only the session's organization is a stand-in. A test that opens
 * a second page passes the same client, as one browser tab has one.
 */
export async function renderMail(
  element: ReactElement,
  searchParams = "",
  client = makeQueryClient()
): Promise<Screen> {
  const screen = await renderLive(
    <RuntimeConfigProvider config={CONFIG}>
      <NextIntlClientProvider
        locale="en"
        messages={{ ...shared, ...en }}
        timeZone="Europe/Istanbul"
      >
        <NuqsTestingAdapter searchParams={searchParams} hasMemory>
          <QueryClientProvider client={client}>
            <CatchPageHide>
              <PageUserProvider renderedFor={signedInUser}>
                <UnsentProvider>{element}</UnsentProvider>
              </PageUserProvider>
            </CatchPageHide>
          </QueryClientProvider>
        </NuqsTestingAdapter>
      </NextIntlClientProvider>
    </RuntimeConfigProvider>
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

/** The text of every row of the list, each of which is one button; the lists of the open mail hold none. */
export function mailRows(screen: Screen): string[] {
  const buttons = screen.byTag("button").map((handle) => handle.text);
  return screen
    .byTag("li")
    .map((item) => item.text)
    .filter((text) => buttons.includes(text));
}

/** Presses Undo in the newest message. */
export async function undo(screen: Screen): Promise<void> {
  const action = toasts[toasts.length - 1]?.action;
  if (!action) throw new Error("The newest message offers no Undo");
  await screen.act(action.onClick);
  await screen.settle();
}

export async function press(screen: Screen, words: string): Promise<void> {
  await button(screen, words).click();
  await screen.settle();
}
