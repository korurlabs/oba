import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";
import { createContext, useContext, type ReactNode } from "react";
import { NextIntlClientProvider } from "next-intl";
import { ApiError } from "@oba/shared/api/axios";
import { cleanup, renderLive, type Screen } from "@oba/shared/testing/live-render";
import en from "@/locales/en.json";
import type {
  ChatChannelCreateRequest,
  ChatChannelResponse,
  ChatChannelUpdateRequest,
} from "../schemas";

// The dialog shell and the select need a browser, so they render in place as
// plain parts; the channel hooks are replaced and the create and update
// requests are recorded. The form, its schema and the messages are real.
let created: ChatChannelCreateRequest[];
let updated: { channelId: string; data: ChatChannelUpdateRequest }[];

const actualDialog = { ...(await import("@oba/ui/sky/dialog")) };
const actualSelect = { ...(await import("@/components/ui/select")) };
const actualChannels = { ...(await import("../hooks/use-chat-channels")) };
const actualMessages = { ...(await import("../hooks/use-chat-messages")) };
const actualSonner = { ...(await import("sonner")) };

const passthrough = ({ children }: { children?: ReactNode }) => <div>{children}</div>;
const idleMutation = () => ({ isPending: false, error: null, reset: () => undefined, mutate: () => undefined });
const SelectContext = createContext<(value: string) => void>(() => undefined);

mock.module("@oba/ui/sky/dialog", () => ({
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
  useUpdateChatChannel: () => ({
    ...idleMutation(),
    mutate: (request: { channelId: string; data: ChatChannelUpdateRequest }) => updated.push(request),
  }),
  useCreateChatChannel: () => ({
    ...idleMutation(),
    mutate: (request: ChatChannelCreateRequest) => created.push(request),
  }),
}));
mock.module("../hooks/use-chat-messages", () => ({
  ...actualMessages,
  useChatOrganizationId: () => "org-1",
}));
mock.module("sonner", () => ({
  ...actualSonner,
  toast: { ...actualSonner.toast, success: () => undefined },
}));
afterAll(() => {
  mock.module("@oba/ui/sky/dialog", () => actualDialog);
  mock.module("@/components/ui/select", () => actualSelect);
  mock.module("../hooks/use-chat-channels", () => actualChannels);
  mock.module("../hooks/use-chat-messages", () => actualMessages);
  mock.module("sonner", () => actualSonner);
});
afterEach(cleanup);

const { ChatChannelDialog, chatChannelErrorKey } = await import("./chat-channel-dialog");

const t = en.chat.channels.dialog;

async function openDialog(channel?: ChatChannelResponse): Promise<Screen> {
  const screen = await renderLive(
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      <ChatChannelDialog open onOpenChange={() => undefined} channel={channel} />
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
  updated = [];
});

describe("ChatChannelDialog create", () => {
  test("a text channel is created with type TEXT and the GENERAL purpose, with no purpose, visibility or members to choose", async () => {
    const screen = await openDialog();
    for (const field of ["Purpose", "Visibility", "Private", "Members"]) expect(screen.text()).not.toContain(field);
    await nameAndSubmit(screen);

    expect(created).toEqual([
      { name: "lounge", type: "TEXT", purpose: "GENERAL" },
    ]);
  });

  test("a voice channel is created with type VOICE and the GENERAL purpose", async () => {
    const screen = await openDialog();
    await screen.byText(t.typeVoice)?.click();
    await screen.settle();
    await nameAndSubmit(screen);

    expect(created).toEqual([
      { name: "lounge", type: "VOICE", purpose: "GENERAL" },
    ]);
  });
});

const publicChannel: ChatChannelResponse = {
  id: "c-1",
  name: "lounge",
  slug: "lounge",
  type: "TEXT",
  purpose: "GENERAL",
  visibility: "PUBLIC",
  member: true,
  memberCount: 3,
  spaceId: "s-1",
  spaceGroupId: null,
  position: 0,
  topic: null,
  createdAt: "2026-12-01T00:00:00Z",
};

describe("ChatChannelDialog change", () => {
  test("sends the new name and no visibility or members, which the server refuses or ignores", async () => {
    await nameAndSubmit(await openDialog({ ...publicChannel, name: "hall" }));

    expect(updated).toEqual([{ channelId: "c-1", data: { name: "lounge", purpose: "GENERAL" } }]);
  });
});

describe("chatChannelErrorKey", () => {
  test("explains a channel that is gone", () => {
    const refused = new ApiError("refused", { status: 404, code: "KAZ_NOT_015" });

    expect(chatChannelErrorKey(refused)).toBe("notFound");
    expect(en.chat.channels.errors.notFound).toContain("no longer exists");
  });

  test("is null for an unmapped refusal", () => {
    expect(chatChannelErrorKey(new ApiError("refused", { status: 422, code: "GEN_VAL_001" }))).toBeNull();
  });
});
