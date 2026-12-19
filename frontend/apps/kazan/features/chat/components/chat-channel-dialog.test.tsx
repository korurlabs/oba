import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";
import { createContext, useContext, type ReactNode } from "react";
import { NextIntlClientProvider } from "next-intl";
import { cleanup, renderLive, type Screen } from "@oba/shared/testing/live-render";
import en from "@/locales/en.json";
import type { ChatChannelCreateRequest } from "../schemas";

// The dialog shell and the select need a browser, so they render in place as
// plain parts; the channel and member hooks are replaced and the create
// request is recorded. The form, its schema and the messages are real.
let created: ChatChannelCreateRequest[];

const actualDialog = { ...(await import("@/components/ui/dialog")) };
const actualSelect = { ...(await import("@/components/ui/select")) };
const actualChannels = { ...(await import("../hooks/use-chat-channels")) };
const actualMessages = { ...(await import("../hooks/use-chat-messages")) };
const actualSonner = { ...(await import("sonner")) };

const passthrough = ({ children }: { children?: ReactNode }) => <div>{children}</div>;
const idleMutation = () => ({ isPending: false, error: null, reset: () => undefined, mutate: () => undefined });
const SelectContext = createContext<(value: string) => void>(() => undefined);

mock.module("@/components/ui/dialog", () => ({
  ...actualDialog,
  Dialog: passthrough,
  DialogContent: passthrough,
  DialogHeader: passthrough,
  DialogFooter: passthrough,
  DialogTitle: ({ children }: { children: ReactNode }) => <h2>{children}</h2>,
  DialogDescription: ({ children }: { children: ReactNode }) => <p>{children}</p>,
}));
mock.module("@/components/ui/select", () => ({
  ...actualSelect,
  Select: ({ onValueChange, children }: { onValueChange: (value: string) => void; children?: ReactNode }) => (
    <SelectContext.Provider value={onValueChange}>{children}</SelectContext.Provider>
  ),
  SelectTrigger: () => null,
  SelectValue: () => null,
  SelectContent: passthrough,
  SelectGroup: passthrough,
  SelectItem: ({ value, children }: { value: string; children?: ReactNode }) => {
    const choose = useContext(SelectContext);
    return (
      <button type="button" onClick={() => choose(value)}>
        {children}
      </button>
    );
  },
}));
mock.module("../hooks/use-chat-channels", () => ({
  ...actualChannels,
  useChatChannels: () => ({ data: [] }),
  useUpdateChatChannel: idleMutation,
  useCreateChatChannel: () => ({
    ...idleMutation(),
    mutate: (request: ChatChannelCreateRequest) => created.push(request),
  }),
}));
mock.module("../hooks/use-chat-messages", () => ({
  ...actualMessages,
  useChatOrganizationId: () => "org-1",
  useChatMeId: () => "u-admin",
  useChatMembers: () => ({ data: undefined, isLoading: false }),
}));
mock.module("sonner", () => ({
  ...actualSonner,
  toast: { ...actualSonner.toast, success: () => undefined },
}));
afterAll(() => {
  mock.module("@/components/ui/dialog", () => actualDialog);
  mock.module("@/components/ui/select", () => actualSelect);
  mock.module("../hooks/use-chat-channels", () => actualChannels);
  mock.module("../hooks/use-chat-messages", () => actualMessages);
  mock.module("sonner", () => actualSonner);
});
afterEach(cleanup);

const { ChatChannelDialog } = await import("./chat-channel-dialog");

const t = en.chat.channels.dialog;

async function openCreateDialog(): Promise<Screen> {
  const screen = await renderLive(
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      <ChatChannelDialog open onOpenChange={() => undefined} />
    </NextIntlClientProvider>
  );
  await screen.settle();
  return screen;
}

async function nameAndSubmit(screen: Screen): Promise<void> {
  await screen.byAttribute("name", "name")[0]?.change("lounge");
  await screen.byTag("form")[0]?.submit();
  await screen.settle();
}

beforeEach(() => {
  created = [];
});

describe("ChatChannelDialog create", () => {
  test("a text channel is created with type TEXT and its purpose", async () => {
    const screen = await openCreateDialog();
    await screen.byText(t.purposePullRequests)?.click();
    await nameAndSubmit(screen);

    expect(created).toEqual([
      { name: "lounge", type: "TEXT", visibility: "PUBLIC", purpose: "PULL_REQUESTS", memberIds: undefined },
    ]);
  });

  test("a voice channel is created with type VOICE and the GENERAL purpose, whose choice it hides", async () => {
    const screen = await openCreateDialog();
    await screen.byText(t.purposePullRequests)?.click();
    await screen.byText(t.typeVoice)?.click();
    await screen.settle();

    expect(screen.text()).not.toContain(t.purpose);
    await nameAndSubmit(screen);

    expect(created).toEqual([
      { name: "lounge", type: "VOICE", visibility: "PUBLIC", purpose: "GENERAL", memberIds: undefined },
    ]);
  });
});
