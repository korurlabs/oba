import { afterAll, describe, expect, mock, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { NextIntlClientProvider } from "next-intl";
import { FormProvider, useForm } from "react-hook-form";
import shared from "@oba/shared/locales/en.json";
import en from "@/locales/en.json";
import type { PullRequestShareFormValues } from "../schemas";

// The reader and the member list are stand-ins, so no request goes out; the fields and the messages are real.
const actualChatMessages = { ...(await import("@/features/chat/hooks/use-chat-messages")) };

mock.module("@/features/chat/hooks/use-chat-messages", () => ({
  ...actualChatMessages,
  useChatMeId: () => "u-admin",
  useChatMembers: () => ({ data: [], isPending: false, isError: false, error: null }),
}));
afterAll(() => {
  mock.module("@/features/chat/hooks/use-chat-messages", () => actualChatMessages);
});

const { PullRequestShareFields } = await import("./pull-request-share-form");
const { toShareUpdateRequestKeepingNote } = await import("../hooks/use-pull-request-share-form");

const messages = { ...shared, ...en };
const STORED_NOTE = "Merged for testing in prod";

const storedValues: PullRequestShareFormValues = {
  status: "IN_REVIEW",
  note: STORED_NOTE,
  reviewerIds: [],
  relatedTicketIds: [],
};

function Harness({ noteReadOnly }: { noteReadOnly: boolean }) {
  const form = useForm<PullRequestShareFormValues>({ defaultValues: storedValues });
  return (
    <FormProvider {...form}>
      <PullRequestShareFields control={form.control} disabled={false} noteReadOnly={noteReadOnly} />
    </FormProvider>
  );
}

function markup(noteReadOnly: boolean): string {
  return renderToStaticMarkup(
    <QueryClientProvider client={new QueryClient()}>
      <NextIntlClientProvider locale="en" messages={messages} timeZone="UTC">
        <Harness noteReadOnly={noteReadOnly} />
      </NextIntlClientProvider>
    </QueryClientProvider>,
  );
}

/** The `disabled` attribute, not the `disabled:` utility classes every textarea carries. */
const DISABLED_ATTRIBUTE = /\sdisabled=""/;

function noteTag(html: string): string {
  const tag = html.match(/<textarea[^>]*name="note"[^>]*>/)?.[0];
  if (!tag) throw new Error("The note field was not rendered");
  return tag;
}

describe("PullRequestShareFields", () => {
  test("lets the author change the note", () => {
    const html = markup(false);
    expect(noteTag(html)).not.toMatch(DISABLED_ATTRIBUTE);
    expect(html).not.toContain(en.pullRequests.form.noteAuthorOnly);
  });

  /**
   * An organization admin edits an agent's share, but the card names the agent as the writer of its note.
   */
  test("shows a reader who did not write the share the stored note disabled, with the reason", () => {
    const html = markup(true);
    expect(noteTag(html)).toMatch(DISABLED_ATTRIBUTE);
    expect(html).toContain(`>${STORED_NOTE}</textarea>`);
    expect(html).toContain(en.pullRequests.form.noteAuthorOnly);
  });
});

describe("toShareUpdateRequestKeepingNote", () => {
  test("sends the stored note with the reader's status and reviewers", () => {
    const edited = { ...storedValues, status: "MERGED" as const, note: "Another note", reviewerIds: ["u-2"] };
    expect(toShareUpdateRequestKeepingNote(edited, STORED_NOTE)).toEqual({
      status: "MERGED",
      note: STORED_NOTE,
      reviewerIds: ["u-2"],
      relatedTicketIds: [],
    });
  });

  test("keeps a share without a note without one", () => {
    expect(toShareUpdateRequestKeepingNote({ ...storedValues, note: "" }, null).note).toBeNull();
  });
});
