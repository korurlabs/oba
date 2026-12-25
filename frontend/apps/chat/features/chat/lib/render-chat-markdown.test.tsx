import { describe, expect, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import en from "@/locales/en.json";
import { renderChatMarkdown } from "./render-chat-markdown";

function render(content: string, trailing: React.ReactNode = <i>end</i>): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      {renderChatMarkdown(content, {
        users: {},
        ticketRefs: [],
        linkedTickets: [],
        meId: undefined,
        mentionsMe: false,
        labels: { unknownMember: "unknown member", unknownTicket: "unknown ticket" },
        trailing,
      })}
    </NextIntlClientProvider>,
  );
}

describe("renderChatMarkdown with something after the text", () => {
  test("ends the last paragraph's own line", () => {
    const html = render("First\n\nLast");
    expect(html).toMatch(/Last<\/span><i>end<\/i><\/p>$/);
    expect(html.match(/<i>/g)).toHaveLength(1);
  });

  for (const [what, content, closing] of [
    ["a list", "- one\n- two", "</ul>"],
    ["a quote", "> said", "</blockquote>"],
    ["code", "```\nx = 1\n```", "</div>"],
  ] as const) {
    test(`takes a line of its own after ${what}`, () => {
      expect(render(content)).toEndWith(`${closing}<p><i>end</i></p>`);
    });
  }

  test("adds no line when there is nothing to add", () => {
    expect(render("- one", null)).toEndWith("</ul>");
  });
});
