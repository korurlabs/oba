import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";
import { createContext, useContext, useState, type ComponentProps, type ReactNode } from "react";
import { QueryClient, QueryClientProvider, useQuery } from "@tanstack/react-query";
import { NextIntlClientProvider } from "next-intl";
import { useFormContext } from "react-hook-form";
import { ApiError } from "@oba/shared/api/axios";
import { cleanup, renderLive, type Screen } from "@oba/shared/testing/live-render";
import en from "@/locales/en.json";
import { CHAT_KEYS } from "../hooks/query-keys";
import type { ChatChannelResponse, ChatMemberResponse, ChatSpaceForm, ChatSpaceResponse } from "../schemas";

// The dialog shell and the selects need a browser, so they render in place as
// plain parts, and the API module records its calls. The form, its schema,
// the save and the messages are real.
const actualDialog = { ...(await import("@oba/ui/sky/dialog")) };
const actualSelect = { ...(await import("@/components/ui/select")) };
const actualFields = { ...(await import("@oba/shared/features/form/components")) };
const actualAlert = { ...(await import("@/components/ui/alert-dialog")) };
const actualApi = { ...(await import("../api")) };
const actualChannels = { ...(await import("../hooks/use-chat-channels")) };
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
  memberIds: ["u-1"],
  users: {
    "u-1": { userId: "u-1", firstName: "Ada", lastName: "Sample", email: null, member: true },
    "u-2": { userId: "u-2", firstName: "Ben", lastName: "Sample", email: null, member: true },
  },
  createdAt: "2026-12-01T00:00:00Z",
};

let calls: unknown[][];
let toasts: string[];
let channels: ChatChannelResponse[];
let deleteError: Error | null;
let removeGroupError: Error | null;
let addPeopleError: Error | null;
/** The space as the server has it, which the dialog shows; a rename on another version is refused. */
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
mock.module("@/components/ui/alert-dialog", () => ({
  ...actualAlert,
  AlertDialog: ({ open, children }: { open: boolean; children: ReactNode }) =>
    open ? <div role="alertdialog">{children}</div> : null,
  AlertDialogContent: passthrough,
  AlertDialogHeader: passthrough,
  AlertDialogFooter: passthrough,
  AlertDialogTitle: passthrough,
  AlertDialogDescription: passthrough,
  AlertDialogCancel: passthrough,
  AlertDialogAction: ({ children, onClick, disabled }: ComponentProps<"button">) => (
    <button type="button" data-confirm="" onClick={onClick} disabled={disabled}>
      {children}
    </button>
  ),
}));
mock.module("../hooks/use-chat-channels", () => ({ ...actualChannels, useChatChannels: () => ({ data: channels }) }));
mock.module("../api", () => ({
  ...actualApi,
  deleteChatSpace: async (spaceId: string) => {
    calls.push(["delete", spaceId]);
    if (deleteError) throw deleteError;
  },
  listChatMembers: async (...args: unknown[]) => {
    calls.push(["readers", ...args]);
    return { data: [me, reader, other].filter(({ userId }) => stored.memberIds.includes(userId)) };
  },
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
  addChatSpaceMembers: async (spaceId: string, data: { userIds: string[] }) => {
    calls.push(["addPeople", spaceId, data]);
    if (addPeopleError) throw addPeopleError;
    stored = { ...stored, memberIds: [...stored.memberIds, ...data.userIds] };
    return { data: stored };
  },
  removeChatSpaceMember: async (spaceId: string, userId: string) => {
    calls.push(["removePerson", spaceId, userId]);
    stored = { ...stored, memberIds: stored.memberIds.filter((id) => id !== userId) };
  },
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
  mock.module("@/components/ui/alert-dialog", () => actualAlert);
  mock.module("../hooks/use-chat-channels", () => actualChannels);
  mock.module("../api", () => actualApi);
  mock.module("../hooks/use-chat-messages", () => actualMessages);
  mock.module("sonner", () => actualSonner);
});
beforeEach(() => {
  calls = [];
  toasts = [];
  channels = [];
  deleteError = null;
  removeGroupError = null;
  addPeopleError = null;
  stored = space;
});
afterEach(cleanup);

const { ChatSpaceDialog } = await import("./chat-space-dialog");

function OpenDialog({ creating }: { creating: boolean }) {
  const [open, setOpen] = useState(true);
  const { data: current } = useQuery({ queryKey: CHAT_KEYS.spaces("o-1"), queryFn: async () => stored, initialData: space });
  return (
    <>
      <ChatSpaceDialog open={open} onOpenChange={setOpen} space={creating ? undefined : current} />
      <p>{open ? "settings open" : "settings closed"}</p>
    </>
  );
}

async function render(creating = false): Promise<Screen> {
  const screen = await renderLive(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
        <OpenDialog creating={creating} />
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

  test("an admin who is not on the space can add themselves; a new space adds its creator by itself", async () => {
    const screen = await render();
    await screen.byAttribute("data-offered-person", "u-me")[0]?.click();
    await save(screen);
    expect(writes()).toEqual([["addPeople", "s-1", { userIds: ["u-me"] }]]);
    await cleanup();

    const created = await render(true);
    expect(created.byAttribute("data-offered-person", "u-2")).toHaveLength(1);
    expect(created.byAttribute("data-offered-person", "u-me")).toHaveLength(0);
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

  describe("people after a save that failed halfway", () => {
    const pickBen = async (screen: Screen) => {
      await screen.byAttribute("data-offered-person", "u-2")[0]?.click();
    };
    const removePerson = async (screen: Screen, name: string) => {
      await screen.byAttribute("aria-label", `Remove ${name} Sample`)[0]?.click();
      await screen.settle();
    };
    /** Ben is added, then the server refuses to unassign the group. */
    const failHalfway = async () => {
      removeGroupError = new Error("refused");
      const screen = await render();
      await screen.byAttribute("name", "name")[0]?.change("Mine");
      await pickBen(screen);
      await screen.byAttribute("aria-label", "Remove Everyone")[0]?.click();
      await save(screen);
      expect(screen.text()).toContain("settings open");
      removeGroupError = null;
      calls = [];
      return screen;
    };

    test("someone added and then removed is not added again, and the other edits stay", async () => {
      const screen = await failHalfway();
      await removePerson(screen, "Ben");
      await save(screen);
      expect(writes()).toEqual([
        ["removePerson", "s-1", "u-2"],
        ["removeGroup", "s-1", "og-1"],
      ]);
      expect(stored).toMatchObject({ name: "Mine", memberIds: ["u-1"] });
    });

    test("someone removed and then picked again is added", async () => {
      const screen = await failHalfway();
      await removePerson(screen, "Ben");
      await pickBen(screen);
      await save(screen);
      expect(writes()).toContainEqual(["addPeople", "s-1", { userIds: ["u-2"] }]);
      expect(stored.memberIds).toEqual(["u-1", "u-2"]);
    });

    test("someone the server refused stays picked", async () => {
      addPeopleError = new Error("refused");
      const screen = await render();
      await pickBen(screen);
      await save(screen);
      addPeopleError = null;
      await save(screen);
      expect(writes()).toEqual(Array(2).fill(["addPeople", "s-1", { userIds: ["u-2"] }]));
      expect(screen.text()).toContain("settings closed");
    });
  });

  test("a picked person whom someone else added is not added again after a removal here", async () => {
    const screen = await render();
    await screen.byAttribute("data-offered-person", "u-2")[0]?.click();
    stored = { ...stored, memberIds: ["u-1", "u-2"] };
    for (const name of ["Ada", "Ben"]) {
      await screen.byAttribute("aria-label", `Remove ${name} Sample`)[0]?.click();
      await screen.settle();
    }
    await save(screen);
    expect(writes().map(([name]) => name)).toEqual(["removePerson", "removePerson"]);
  });

  test("asks before it deletes the space, then closes without reading its people again", async () => {
    const screen = await render();
    await screen.byText("Delete space")?.click();
    expect(screen.text()).toContain("Delete Korur?");
    expect(writes()).toEqual([]);

    const read = calls.length;
    await screen.byAttribute("data-confirm", "")[0]?.click();
    await screen.settle();
    expect(calls.slice(read)).toEqual([["delete", "s-1"]]);
    expect(toasts).toEqual(["Korur was deleted."]);
    expect(screen.text()).toContain("settings closed");
  });

  test("keeps the question open when the server refuses the delete", async () => {
    deleteError = new Error("refused");
    const screen = await render();
    await screen.byText("Delete space")?.click();
    await screen.byAttribute("data-confirm", "")[0]?.click();
    await screen.settle();
    expect(toasts).toEqual(["refused"]);
    expect(screen.byAttribute("role", "alertdialog")).toHaveLength(1);
    expect(screen.text()).toContain("settings open");
  });

  test("a space that still holds a channel cannot be deleted", async () => {
    channels = [{ id: "c-1", spaceId: "s-1" } as ChatChannelResponse];
    const screen = await render();
    expect(screen.byText("Delete space")?.disabled).toBe(true);
    expect(screen.text()).toContain(en.chat.spaces.dialog.deleteBlocked);
  });
});
