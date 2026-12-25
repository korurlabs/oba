import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";
import { createContext, useContext, type ReactNode } from "react";
import { NextIntlClientProvider } from "next-intl";
import { ApiError } from "@oba/shared/api/axios";
import { cleanup, renderLive, type Screen } from "@oba/shared/testing/live-render";
import en from "@/locales/en.json";
import nl from "@/locales/nl.json";
import tr from "@/locales/tr.json";
import type {
  ChatChannelCreateRequest,
  ChatChannelResponse,
  ChatChannelUpdateRequest,
  ChatSpaceResponse,
} from "../schemas";

// The dialog shell and the select need a browser, so they render in place as
// plain parts; the channel and space hooks are replaced and the create and
// update requests are recorded. The form, its schema and the messages are real.
let created: ChatChannelCreateRequest[];
let updated: { channelId: string; data: ChatChannelUpdateRequest }[];
/** What the server answers to an update; null accepts it. */
let refusal: Error | null;

function space(id: string, name: string, groups: { id: string; name: string }[]): ChatSpaceResponse {
  return {
    id,
    version: 0,
    name,
    position: 0,
    member: true,
    memberCount: 2,
    groups: groups.map((group, position) => ({ ...group, version: 0, position })),
    organizationGroups: [],
    memberIds: [],
    users: {},
    createdAt: "2026-12-01T00:00:00Z",
  };
}

const spaces = [
  space("s-1", "Korur", [{ id: "g-1", name: "Engineering" }]),
  space("s-2", "Korurtay", [{ id: "g-2", name: "Sales" }]),
];

const actualDialog = { ...(await import("@oba/ui/sky/dialog")) };
const actualSelect = { ...(await import("@/components/ui/select")) };
const actualChannels = { ...(await import("../hooks/use-chat-channels")) };
const actualMessages = { ...(await import("../hooks/use-chat-messages")) };
const actualSpaces = { ...(await import("../hooks/use-chat-spaces")) };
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
    mutate: (
      request: { channelId: string; data: ChatChannelUpdateRequest },
      { onError }: { onError: (error: Error) => void },
    ) => {
      updated.push(request);
      if (refusal) onError(refusal);
    },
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
mock.module("../hooks/use-chat-spaces", () => ({
  ...actualSpaces,
  useChatSpaces: () => ({ data: spaces }),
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
  mock.module("../hooks/use-chat-spaces", () => actualSpaces);
});
afterEach(cleanup);

const { ChatChannelChangedError } = actualChannels;
const { ChatChannelDialog, ChatChannelWriteError, chatChannelErrorKey } = await import("./chat-channel-dialog");

const t = en.chat.channels.dialog;

async function openDialog(props: Partial<Parameters<typeof ChatChannelDialog>[0]> = {}): Promise<Screen> {
  const screen = await renderLive(
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      <ChatChannelDialog open onOpenChange={() => undefined} {...props} />
    </NextIntlClientProvider>
  );
  await screen.settle();
  return screen;
}

async function submit(screen: Screen): Promise<void> {
  await screen.byTag("form")[0]?.submit();
  await screen.settle();
}

beforeEach(() => {
  created = [];
  updated = [];
  refusal = null;
});

describe("ChatChannelDialog create", () => {
  test("creates a public text channel in the first space without a group, with no visibility or members to choose", async () => {
    const screen = await openDialog();
    for (const field of ["Purpose", "Visibility", "Private", "Members"]) expect(screen.text()).not.toContain(field);
    await screen.byAttribute("name", "name")[0]?.change("  lounge ");
    await submit(screen);

    expect(created).toEqual([
      { name: "lounge", type: "TEXT", purpose: "GENERAL", spaceId: "s-1", spaceGroupId: null, topic: null },
    ]);
  });

  test("a voice channel goes into the space and group it was opened from, with its topic", async () => {
    const screen = await openDialog({ spaceId: "s-2", spaceGroupId: "g-2" });
    await screen.byText(t.typeVoice)?.click();
    await screen.byAttribute("name", "name")[0]?.change("standup");
    await screen.byAttribute("name", "topic")[0]?.change(" Daily call ");
    await screen.settle();
    await submit(screen);

    expect(created).toEqual([
      { name: "standup", type: "VOICE", purpose: "GENERAL", spaceId: "s-2", spaceGroupId: "g-2", topic: "Daily call" },
    ]);
  });

  test("refuses a blank name and a topic over 250 characters, as the server does", async () => {
    const screen = await openDialog();
    await screen.byAttribute("name", "name")[0]?.change("   ");
    await screen.byAttribute("name", "topic")[0]?.change("x".repeat(251));
    await submit(screen);

    expect(created).toEqual([]);
    expect(screen.text()).toContain(t.nameRequired);
    expect(screen.text()).toContain(t.topicTooLong);
  });
});

const groupedChannel: ChatChannelResponse = {
  id: "c-1",
  version: 4,
  name: "lounge",
  slug: "lounge",
  type: "TEXT",
  purpose: "GENERAL",
  visibility: "PUBLIC",
  member: true,
  memberCount: 3,
  spaceId: "s-1",
  spaceGroupId: "g-1",
  position: 0,
  topic: "Coffee",
  createdAt: "2026-12-01T00:00:00Z",
};

describe("ChatChannelDialog change", () => {
  test("sends every field with the version the admin saw; a cleared topic is null", async () => {
    const screen = await openDialog({ channel: groupedChannel });
    await screen.byAttribute("name", "topic")[0]?.change("");
    await submit(screen);

    expect(updated).toEqual([
      {
        channelId: "c-1",
        data: { name: "lounge", purpose: "GENERAL", spaceId: "s-1", spaceGroupId: "g-1", topic: null, version: 4 },
      },
    ]);
  });

  test("a move to another space starts without a group", async () => {
    const screen = await openDialog({ channel: groupedChannel });
    await screen.byText("Korurtay")?.click();
    await screen.settle();
    expect(screen.text()).toContain(t.noGroup);
    await submit(screen);

    expect(updated[0]?.data).toMatchObject({ spaceId: "s-2", spaceGroupId: null });
  });

  test("no group takes a grouped channel to the top of its own space", async () => {
    const screen = await openDialog({ channel: groupedChannel });
    await screen.byText(t.noGroup)?.click();
    await screen.settle();
    await submit(screen);

    expect(updated[0]?.data).toMatchObject({ spaceId: "s-1", spaceGroupId: null });
  });

  test("after a change by someone else the next save keeps the edits, takes over the rest and sends the new version", async () => {
    refusal = new ChatChannelChangedError({ ...groupedChannel, name: "cafe", topic: "Tea", version: 9 });
    const screen = await openDialog({ channel: groupedChannel });
    await screen.byAttribute("name", "name")[0]?.change("bar");
    await submit(screen);
    refusal = null;
    await submit(screen);

    expect(updated.map(({ data }) => [data.name, data.topic, data.version])).toEqual([
      ["bar", "Coffee", 4],
      ["bar", "Tea", 9],
    ]);
  });

  test("tells the channel's new name in every language", async () => {
    const error = new ChatChannelChangedError({ ...groupedChannel, name: "cafe" });
    for (const [locale, messages] of Object.entries({ en, nl, tr })) {
      const screen = await renderLive(
        <NextIntlClientProvider locale={locale} messages={messages} timeZone="UTC">
          <ChatChannelWriteError error={error} />
        </NextIntlClientProvider>,
      );
      expect(screen.text()).toContain(messages.chat.channels.errors.changed.replace("{name}", "cafe"));
    }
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
