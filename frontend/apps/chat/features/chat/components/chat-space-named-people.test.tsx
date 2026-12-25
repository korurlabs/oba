import { afterAll, afterEach, expect, mock, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import { cleanup, renderLive } from "@oba/shared/testing/live-render";
import en from "@/locales/en.json";
import type { ChatSpaceResponse } from "../schemas";

const removed: unknown[] = [];
const clicked: string[] = [];
const toasts: string[] = [];
const actualSonner = { ...(await import("sonner")) };
mock.module("sonner", () => ({
  ...actualSonner,
  toast: { ...actualSonner.toast, success: (text: string) => toasts.push(text) },
}));
const actualMutations = { ...(await import("../hooks/use-chat-space-mutations")) };
mock.module("../hooks/use-chat-space-mutations", () => ({
  ...actualMutations,
  useRemoveChatSpaceMember: () => ({
    isPending: false,
    mutate: (variables: unknown, { onSuccess }: { onSuccess: () => void }) => {
      removed.push(variables);
      onSuccess();
    },
  }),
}));
afterAll(() => {
  mock.module("../hooks/use-chat-space-mutations", () => actualMutations);
  mock.module("sonner", () => actualSonner);
});
afterEach(cleanup);

const { ChatSpaceNamedPeople } = await import("./chat-space-named-people");

const user = (userId: string, firstName: string, member: boolean) => ({
  userId,
  firstName,
  lastName: "Sample",
  email: null,
  member,
});

test("shows every named person by name, marks who left the organization, and removes them", async () => {
  const space = {
    id: "s-1",
    memberIds: ["u-1", "u-2", "u-3"],
    users: { "u-1": user("u-1", "Ada", true), "u-2": user("u-2", "Ben", false) },
  } as unknown as ChatSpaceResponse;
  const screen = await renderLive(
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      <ChatSpaceNamedPeople space={space} disabled={false} onRemove={(userId) => clicked.push(userId)} />
    </NextIntlClientProvider>,
  );

  const { formerMember, unknown } = en.chat.userCard;
  expect(screen.byTag("li").map((row) => row.text)).toEqual(["Ada Sample", `Ben Sample${formerMember}`, unknown]);
  await screen.byAttribute("aria-label", "Remove Ben Sample")[0]?.click();
  expect(clicked).toEqual(["u-2"]);
  expect(removed).toEqual([{ spaceId: "s-1", userId: "u-2" }]);
  expect(toasts).toEqual(["Ben Sample was removed from the named people."]);
});
