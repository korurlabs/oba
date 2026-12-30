import { afterAll, describe, expect, mock, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import type { ReactElement, ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";

import sharedMessages from "@oba/shared/locales/en";
import appMessages from "@/locales/en.json";

// The dialog's content sits in a portal that a static render leaves out, so the
// dialog shows it in place. The dialog body is real.
const actualDialog = { ...(await import("@oba/ui/sky/dialog")) };
const passthrough = ({ children }: { children?: ReactNode }) => <div>{children}</div>;
mock.module("@oba/ui/sky/dialog", () => ({
  ...actualDialog,
  Dialog: passthrough,
  DialogContent: passthrough,
  DialogHeader: passthrough,
  DialogFooter: passthrough,
  DialogTitle: ({ children }: { children: ReactNode }) => <h2>{children}</h2>,
  DialogDescription: ({ children }: { children: ReactNode }) => <p>{children}</p>,
}));
afterAll(() => {
  mock.module("@oba/ui/sky/dialog", () => actualDialog);
});

const { TokenReveal } = await import("./token-reveal");

const messages = { ...sharedMessages, ...appMessages };

/** A static render inside the app's real English messages, as its provider gives them. */
function markup(node: ReactElement): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={messages} timeZone="UTC">
      {node}
    </NextIntlClientProvider>
  );
}

const TOKEN = "skt_secret";

function render(): string {
  return markup(<TokenReveal token={TOKEN} machineName="laptop" onClose={() => undefined} />);
}

describe("TokenReveal", () => {
  /** The person types the variable name before the token, so the token never reaches the command line. */
  test("shows the stdin command and leaves the token out of it", () => {
    const html = render();
    expect(html).toContain(
      "kagi secrets set --personal --path /skills/recorder --from-file /dev/stdin"
    );
    expect(html).toContain("SKILLS_RECORDER_TOKEN=</code>, paste the token");
    expect(html).toContain("press Enter and then Ctrl-D");
    expect(html.split(TOKEN)).toHaveLength(2);
    expect(html).not.toContain(`SKILLS_RECORDER_TOKEN=${TOKEN}`);
  });
});

describe("TokenReveal for an agent's cloud key", () => {
  function renderKey(): string {
    return markup(
      <TokenReveal
        token={TOKEN}
        machineName="cloud"
        agentName="Pentest agent"
        onClose={() => undefined}
      />
    );
  }

  test("names the agent and shows the key once", () => {
    const html = renderKey();
    expect(html).toContain("Cloud key for Pentest agent");
    expect(html).toContain("the Skills app shows this key only once");
    expect(html.split(TOKEN)).toHaveLength(2);
    expect(html).toContain("I stored the key");
  });

  test("leaves out the personal Kagi command, which would store the key for the admin", () => {
    const html = renderKey();
    expect(html).not.toContain("kagi secrets set");
    expect(html).not.toContain("SKILLS_RECORDER_TOKEN=");
  });
});
