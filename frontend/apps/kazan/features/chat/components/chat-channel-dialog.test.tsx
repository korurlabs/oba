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
  ChatMemberResponse,
} from "../schemas";

// The dialog shell and the select need a browser, so they render in place as
// plain parts; the channel and member hooks are replaced and the create
// and update requests are recorded. The member picker lists its options as
// text. The form, its schema and the messages are real.
let created: ChatChannelCreateRequest[];
let updated: { channelId: string; data: ChatChannelUpdateRequest }[];
let members: ChatMemberResponse[];
let authors: ChatMemberResponse[];
let channels: ChatChannelResponse[];

const actualDialog = { ...(await import("@oba/ui/sky/dialog")) };
const actualSelect = { ...(await import("@/components/ui/select")) };
const actualChannels = { ...(await import("../hooks/use-chat-channels")) };
const actualMessages = { ...(await import("../hooks/use-chat-messages")) };
const actualSonner = { ...(await import("sonner")) };
const actualFormComponents = { ...(await import("@oba/shared/features/form/components")) };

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
  useChatChannels: () => ({ data: channels }),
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
  useChatMeId: () => "u-admin",
  useChatMembers: (params?: { authorsOnly?: boolean }) => ({
    data: params?.authorsOnly ? authors : members,
    isLoading: false,
  }),
}));
mock.module("@oba/shared/features/form/components", () => ({
  ...actualFormComponents,
  SelectField: ({ options }: { options: { value: string; label: string; disabled?: boolean; disabledLabel?: string }[] }) => (
    <ul>
      {options.map((option) => (
        <li key={option.value}>
          {option.label}
          {option.disabled ? ` (${option.disabledLabel})` : ""}
        </li>
      ))}
    </ul>
  ),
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
  mock.module("@oba/shared/features/form/components", () => actualFormComponents);
});
afterEach(cleanup);

const { ChatChannelDialog, chatChannelErrorKey } = await import("./chat-channel-dialog");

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
  updated = [];
  members = [];
  authors = [];
  channels = [];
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

function member(userId: string, firstName: string, chatAccess: boolean, kazanAccess: boolean): ChatMemberResponse {
  return { userId, firstName, lastName: "Doe", email: `${userId}@example.test`, role: "MEMBER", online: false, chatAccess, kazanAccess };
}

const publicChannel: ChatChannelResponse = {
  id: "c-1",
  name: "lounge",
  slug: "lounge",
  type: "TEXT",
  purpose: "GENERAL",
  visibility: "PUBLIC",
  member: true,
  memberCount: 3,
  createdAt: "2026-12-01T00:00:00Z",
};

describe("ChatChannelDialog making a channel private", () => {
  async function makePrivate(): Promise<Screen> {
    const screen = await renderLive(
      <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
        <ChatChannelDialog open onOpenChange={() => undefined} channel={publicChannel} />
      </NextIntlClientProvider>
    );
    await screen.settle();
    await screen.byText(t.visibilityPrivate)?.click();
    await screen.settle();
    return screen;
  }

  test("prefills the authors who hold Chat, whatever their Kazan access", async () => {
    authors = [
      member("u-admin", "Admin", true, true),
      member("u-chat", "Chatty", true, false),
      member("u-kazan", "Kaz", false, true),
    ];
    const screen = await makePrivate();
    await screen.byTag("form")[0]?.submit();
    await screen.settle();

    expect(updated).toEqual([
      {
        channelId: "c-1",
        data: { name: "lounge", visibility: "PRIVATE", purpose: "GENERAL", memberIds: ["u-chat"] },
      },
    ]);
  });

  test("marks a member without Chat access as such in the picker", async () => {
    members = [member("u-chat", "Chatty", true, false), member("u-kazan", "Kaz", false, true)];
    const screen = await makePrivate();

    expect(screen.text()).toContain(`Kaz Doe (${en.kazan.memberAccess.noChatAccess})`);
    expect(screen.text()).not.toContain(`Chatty Doe (`);
  });
});

describe("ChatChannelDialog purpose choices", () => {
  const dailyUpdates: ChatChannelResponse = { ...publicChannel, id: "c-daily", name: "updates", purpose: "DAILY_UPDATES" };
  const pullRequests: ChatChannelResponse = { ...publicChannel, id: "c-prs", name: "prs", purpose: "PULL_REQUESTS" };

  async function openChangeDialog(channel: ChatChannelResponse): Promise<Screen> {
    const screen = await renderLive(
      <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
        <ChatChannelDialog open onOpenChange={() => undefined} channel={channel} />
      </NextIntlClientProvider>
    );
    await screen.settle();
    return screen;
  }

  test("a new channel offers every purpose and names the holder to delete", async () => {
    channels = [dailyUpdates];
    const screen = await openCreateDialog();

    expect(screen.byText(t.purposeGeneral)).not.toBeNull();
    expect(screen.byText(t.purposePullRequests)).not.toBeNull();
    expect(screen.text()).toContain(t.dailyUpdatesTaken.replace("{name}", "updates"));
    expect(screen.text()).toContain(t.dailyUpdatesTakenDelete);
  });

  test("a GENERAL channel offers only GENERAL and no advice to delete the holder", async () => {
    channels = [publicChannel, dailyUpdates, pullRequests];
    const screen = await openChangeDialog(publicChannel);

    expect(screen.byText(t.purposeGeneral)).not.toBeNull();
    expect(screen.byText(t.purposeDailyUpdates)).toBeNull();
    expect(screen.byText(t.purposePullRequests)).toBeNull();
    expect(screen.text()).not.toContain(t.dailyUpdatesTakenDelete);
    expect(screen.text()).not.toContain(t.pullRequestsTakenDelete);
  });

  test("a purpose channel offers only the purposes and names the holder of the other one", async () => {
    channels = [dailyUpdates, pullRequests];
    const screen = await openChangeDialog(dailyUpdates);

    expect(screen.byText(t.purposeGeneral)).toBeNull();
    expect(screen.byText(t.purposeDailyUpdates)).not.toBeNull();
    expect(screen.text()).toContain(t.pullRequestsTaken.replace("{name}", "prs"));
    expect(screen.text()).toContain(t.pullRequestsTakenDelete);
    expect(screen.text()).not.toContain(t.dailyUpdatesTakenDelete);
    expect(screen.text()).not.toContain(t.dailyUpdatesTaken.replace("{name}", "updates"));
  });

  test("a purpose channel set to private advises only making it public, not choosing General", async () => {
    channels = [dailyUpdates];
    const screen = await openChangeDialog(dailyUpdates);
    await screen.byText(t.visibilityPrivate)?.click();
    await screen.settle();

    expect(screen.text()).toContain(t.autoPostPrivateChange);
    expect(screen.text()).not.toContain(t.autoPostPrivate);
    expect(screen.text()).not.toContain(t.purposeGeneral);
  });
});

describe("chatChannelErrorKey", () => {
  test("explains a member without Chat access in Chat's words", () => {
    const refused = new ApiError("refused", { status: 422, code: "APP_VAL_002" });

    expect(chatChannelErrorKey(refused)).toBe("noChatAccess");
    expect(en.chat.channels.errors.noChatAccess).toContain("Chat access");
  });

  test("is null for an unmapped refusal", () => {
    expect(chatChannelErrorKey(new ApiError("refused", { status: 422, code: "GEN_VAL_001" }))).toBeNull();
  });
});
