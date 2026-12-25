import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";
import { createContext, useContext, useState, type ReactNode } from "react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { NextIntlClientProvider } from "next-intl";
import { useFormContext } from "react-hook-form";
import { ApiError } from "@oba/shared/api/axios";
import { cleanup, renderLive, type Screen } from "@oba/shared/testing/live-render";
import en from "@/locales/en.json";
import type { ChatMemberResponse, ChatSpaceForm, ChatSpaceResponse } from "../schemas";

// The dialog shell and the selects need a browser, so they render in place as
// plain parts, and the API module records its calls. The form, its schema,
// the save and the messages are real.
const actualDialog = { ...(await import("@oba/ui/sky/dialog")) };
const actualSelect = { ...(await import("@/components/ui/select")) };
const actualFields = { ...(await import("@oba/shared/features/form/components")) };
const actualApi = { ...(await import("../api")) };
const actualMessages = { ...(await import("../hooks/use-chat-messages")) };
const actualSonner = { ...(await import("sonner")) };

const passthrough = ({ children }: { children?: ReactNode }) => <div>{children}</div>;
const SelectContext = createContext<(value: string) => void>(() => undefined);

const member = (userId: string, firstName: string): ChatMemberResponse =>
  ({ userId, firstName, lastName: "Sample", email: `${userId}@example.test`, chatAccess: true }) as ChatMemberResponse;
const me = member("u-me", "Sam");
const reader = member("u-1", "Ada");
const other = member("u-2", "Ben");

const space: ChatSpaceResponse = {
  id: "s-1",
  version: 3,
  name: "Korur",
  position: 0,
  member: true,
  memberCount: 2,
  groups: [],
  organizationGroups: [{ id: "og-1", name: "Everyone", type: "EVERYONE" }],
  createdAt: "2026-12-01T00:00:00Z",
};

let calls: unknown[][];
let toasts: string[];
let removeGroupError: Error | null;
/** The space as the server has it; a rename on another version is refused. */
let stored: ChatSpaceResponse;
const record =
  (name: string, data: unknown = null) =>
  async (...args: unknown[]) => {
    calls.push([name, ...args]);
    return { data };
  };

mock.module("@oba/ui/sky/dialog", () => ({
  ...actualDialog,
  Dialog: passthrough,
  DialogContent: passthrough,
  DialogHeader: passthrough,
  DialogFooter: passthrough,
  DialogTitle: passthrough,
  DialogDescription: passthrough,
}));
mock.module("@/components/ui/select", () => ({
  ...actualSelect,
  Select: ({ onValueChange, children }: { onValueChange: (value: string) => void; children: ReactNode }) => (
    <SelectContext.Provider value={onValueChange}>{children}</SelectContext.Provider>
  ),
  SelectTrigger: () => null,
  SelectValue: () => null,
  SelectContent: passthrough,
  SelectItem: function SelectItem({ value, children }: { value: string; children: ReactNode }) {
    const choose = useContext(SelectContext);
    return (
      <button type="button" data-offered-group={value} onClick={() => choose(value)}>
        {children}
      </button>
    );
  },
}));
mock.module("@oba/shared/features/form/components", () => ({
  ...actualFields,
  SelectField: function SelectField({ options }: { options: { value: string; label: string }[] }) {
    const { setValue, getValues } = useFormContext<ChatSpaceForm>();
    return options.map(({ value, label }) => (
      <button
        key={value}
        type="button"
        data-offered-person={value}
        onClick={() => setValue("memberIds", [...getValues("memberIds"), value])}
      >
        {label}
      </button>
    ));
  },
}));
mock.module("../api", () => ({
  ...actualApi,
  listChatMembers: record("readers", [reader]),
  listChatOrganizationGroups: async () => ({
    data: [
      { id: "og-1", name: "Everyone", memberCount: 4 },
      { id: "og-2", name: "Owners", memberCount: 1 },
    ],
  }),
  listChatSpaces: async () => ({ data: [stored] }),
  renameChatSpace: async (spaceId: string, data: { name: string; version: number }) => {
    calls.push(["rename", spaceId, data]);
    if (data.version !== stored.version) throw new ApiError("outdated", { code: "KAZ_STA_049", status: 409 });
    stored = { ...stored, name: data.name, version: stored.version + 1 };
    return { data: stored };
  },
  addChatSpaceMembers: record("addPeople"),
  addChatSpaceOrganizationGroups: record("addGroups"),
  removeChatSpaceOrganizationGroup: async (...args: unknown[]) => {
    calls.push(["removeGroup", ...args]);
    if (removeGroupError) throw removeGroupError;
  },
}));
mock.module("../hooks/use-chat-messages", () => ({
  ...actualMessages,
  useChatOrganizationId: () => "o-1",
  useChatMeId: () => me.userId,
  useChatMembers: () => ({ data: [me, reader, other], isLoading: false, isError: false }),
}));
mock.module("sonner", () => ({
  ...actualSonner,
  toast: { ...actualSonner.toast, success: (text: string) => toasts.push(text), error: (text: string) => toasts.push(text) },
}));
afterAll(() => {
  mock.module("@oba/ui/sky/dialog", () => actualDialog);
  mock.module("@/components/ui/select", () => actualSelect);
  mock.module("@oba/shared/features/form/components", () => actualFields);
  mock.module("../api", () => actualApi);
  mock.module("../hooks/use-chat-messages", () => actualMessages);
  mock.module("sonner", () => actualSonner);
});
beforeEach(() => {
  calls = [];
  toasts = [];
  removeGroupError = null;
  stored = space;
});
afterEach(cleanup);

const { ChatSpaceDialog } = await import("./chat-space-dialog");

function OpenDialog() {
  const [open, setOpen] = useState(true);
  return (
    <>
      <ChatSpaceDialog open={open} onOpenChange={setOpen} space={space} />
      <p>{open ? "settings open" : "settings closed"}</p>
    </>
  );
}

async function render(): Promise<Screen> {
  const screen = await renderLive(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
        <OpenDialog />
      </NextIntlClientProvider>
    </QueryClientProvider>,
  );
  await screen.settle();
  return screen;
}

async function save(screen: Screen): Promise<void> {
  await screen.byTag("form")[0]?.submit();
  await screen.settle();
}

const writes = () => calls.filter(([name]) => name !== "readers");

describe("ChatSpaceDialog", () => {
  test("tells the name someone else gave the space, and the next save uses the typed one", async () => {
    const screen = await render();
    stored = { ...space, name: "Theirs", version: 7 };
    await screen.byAttribute("name", "name")[0]?.change("Mine");
    await save(screen);
    expect(screen.text()).toContain(en.chat.spaces.dialog.changedElsewhere.replace("{name}", "Theirs"));
    expect(screen.text()).toContain("settings open");

    await save(screen);
    expect(writes()).toEqual([
      ["rename", "s-1", { name: "Mine", version: 3 }],
      ["rename", "s-1", { name: "Mine", version: 7 }],
    ]);
    expect(toasts).toEqual([en.chat.spaces.dialog.saved]);
    expect(screen.text()).toContain("settings closed");
  });

  test("offers only the people who do not read the space yet, and adds the chosen ones", async () => {
    const screen = await render();
    expect(screen.byAttribute("data-offered-person", "u-1")).toHaveLength(0);
    await screen.byAttribute("data-offered-person", "u-2")[0]?.click();
    await save(screen);
    expect(writes()).toEqual([["addPeople", "s-1", { userIds: ["u-2"] }]]);
  });

  test("assigns the added organization group and unassigns the removed one", async () => {
    const screen = await render();
    expect(screen.byAttribute("data-offered-group", "og-1")).toHaveLength(0);
    await screen.byAttribute("data-offered-group", "og-2")[0]?.click();
    await screen.byAttribute("aria-label", "Remove Everyone")[0]?.click();
    expect(screen.byAttribute("data-offered-group", "og-1")).toHaveLength(1);
    await save(screen);
    expect(writes()).toEqual([
      ["addGroups", "s-1", { groupIds: ["og-2"] }],
      ["removeGroup", "s-1", "og-1"],
    ]);
  });

  test("stays open with the error when a group change fails, and the next save sends only the rest", async () => {
    removeGroupError = new Error("refused");
    const screen = await render();
    await screen.byAttribute("data-offered-group", "og-2")[0]?.click();
    await screen.byAttribute("aria-label", "Remove Everyone")[0]?.click();
    await save(screen);
    expect(toasts).toEqual(["refused"]);
    expect(screen.text()).toContain("settings open");

    removeGroupError = null;
    calls = [];
    await save(screen);
    expect(writes()).toEqual([["removeGroup", "s-1", "og-1"]]);
    expect(screen.text()).toContain("settings closed");
  });
});
