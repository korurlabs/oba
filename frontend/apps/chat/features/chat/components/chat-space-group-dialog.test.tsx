import { afterAll, afterEach, describe, expect, mock, test } from "bun:test";
import { useState, type ReactNode } from "react";
import { NextIntlClientProvider } from "next-intl";
import { cleanup, renderLive } from "@oba/shared/testing/live-render";
import en from "@/locales/en.json";
import nl from "@/locales/nl.json";
import tr from "@/locales/tr.json";
import type { ChatSpaceGroupSaveVariables } from "../hooks/use-chat-space-mutations";

// The dialog shell needs a browser, so it renders in place; the first save is
// refused because someone else renamed the group. The form and messages are real.
const actualDialog = { ...(await import("@oba/ui/sky/dialog")) };
const actualMutations = { ...(await import("../hooks/use-chat-space-mutations")) };
const { ChatNameChangedError } = actualMutations;
const passthrough = ({ children }: { children?: ReactNode }) => <div>{children}</div>;
let saves: ChatSpaceGroupSaveVariables[] = [];

mock.module("@oba/ui/sky/dialog", () => ({
  ...actualDialog,
  Dialog: passthrough,
  DialogContent: passthrough,
  DialogHeader: passthrough,
  DialogFooter: passthrough,
  DialogTitle: passthrough,
  DialogDescription: passthrough,
}));
mock.module("../hooks/use-chat-space-mutations", () => ({
  ...actualMutations,
  useDeleteChatSpaceGroup: () => ({ isPending: false, mutate: () => undefined }),
  useSaveChatSpaceGroup: () => {
    const [error, setError] = useState<Error | null>(null);
    return {
      isPending: false,
      error,
      reset: () => undefined,
      mutate: (variables: ChatSpaceGroupSaveVariables, { onError }: { onError: (error: Error) => void }) => {
        saves.push(variables);
        const changed = new ChatNameChangedError({ name: "Theirs", version: 7 });
        setError(changed);
        onError(changed);
      },
    };
  },
}));
afterAll(() => {
  mock.module("@oba/ui/sky/dialog", () => actualDialog);
  mock.module("../hooks/use-chat-space-mutations", () => actualMutations);
});
afterEach(cleanup);

const { ChatSpaceGroupDialog } = await import("./chat-space-group-dialog");

describe("ChatSpaceGroupDialog", () => {
  for (const [locale, messages] of Object.entries({ en, nl, tr })) {
    test(`tells the new name of a group someone else renamed, and the next save keeps the typed one (${locale})`, async () => {
      saves = [];
      const group = { id: "g-1", version: 2, name: "Projects", position: 0 };
      const screen = await renderLive(
        <NextIntlClientProvider locale={locale} messages={messages} timeZone="UTC">
          <ChatSpaceGroupDialog spaceId="s-1" group={group} onClose={() => undefined} />
        </NextIntlClientProvider>,
      );
      await screen.byAttribute("name", "name")[0]?.change("Mine");
      await screen.byTag("form")[0]?.submit();
      await screen.settle();
      expect(screen.text()).toContain(messages.chat.spaces.groupDialog.changedElsewhere.replace("{name}", "Theirs"));

      await screen.byTag("form")[0]?.submit();
      await screen.settle();
      expect(saves.map((save) => [save.name, save.group])).toEqual([
        ["Mine", { id: "g-1", version: 2 }],
        ["Mine", { id: "g-1", version: 7 }],
      ]);
    });
  }
});
