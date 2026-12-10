import { describe, expect, test } from "bun:test";
import { NextIntlClientProvider, createTranslator, type Messages } from "next-intl";
import type { ReactElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";

import appMessages from "@/locales/en.json";

import type { SessionDetailResponse } from "../schemas";
import { configReleaseView } from "./config-release";
import { ConfigReleaseBadge } from "./config-release-badge";

const BASE = {
  repositoryId: "repo-1",
  releaseNumber: null,
  releaseState: null,
  deliveredBy: null,
} satisfies Parameters<typeof configReleaseView>[1];

// The real English messages, so each label is checked as a reader sees it.
const messages: Messages = appMessages;
const t = createTranslator({ locale: "en", messages, namespace: "sessions" });

/** A static render inside the app's real English messages, as its provider gives them. */
function markup(node: ReactElement): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={appMessages} timeZone="UTC">
      {node}
    </NextIntlClientProvider>
  );
}

describe("configReleaseView", () => {
  /** A known release reads as its number, links to the paths it delivered and says how it arrived. */
  test("a matched release links to its delivered paths", () => {
    const view = configReleaseView(t, {
      ...BASE,
      releaseNumber: 7,
      releaseState: "FRESH",
      deliveredBy: "LAUNCHER",
    });
    expect(view.label).toBe("Config release 7");
    expect(view.href).toBe("/rules?scope=repository%3Arepo-1&release=7");
    expect(view.state?.text).toBe("Fresh");
    expect(view.state?.variant).toBe("success");
    expect(view.deliveredBy).toBe("Delivered by the launcher");
  });

  /** A cached or stale release keeps its link and says why the session did not run the newest one. */
  test("cached and stale keep the release and say why", () => {
    const cached = configReleaseView(t, {
      ...BASE,
      releaseNumber: 6,
      releaseState: "CACHED",
    });
    expect(cached.href).not.toBeNull();
    expect(cached.state?.description).toContain("cached on the machine");
    const stale = configReleaseView(t, {
      ...BASE,
      releaseNumber: 6,
      releaseState: "STALE",
      deliveredBy: "HOOK",
    });
    expect(stale.state?.variant).toBe("warning");
    expect(stale.state?.description).toContain("waiting for a restart");
    expect(stale.deliveredBy).toBe("Delivered by the SessionStart hook");
  });

  /** A hash that matches no release is not passed off as a release. */
  test("an unverified hash names no release and links nowhere", () => {
    const view = configReleaseView(t, { ...BASE, releaseState: "UNVERIFIED" });
    expect(view.label).toBe("Unknown config release");
    expect(view.href).toBeNull();
    expect(view.state?.variant).toBe("error");
  });

  /** A session without a release reads apart from one that reported nothing. */
  test("NONE is a session without a release, unlike a session that reported nothing", () => {
    expect(configReleaseView(t, { ...BASE, releaseState: "NONE" }).label).toBe("No config release");
    const unreported = configReleaseView(t, BASE);
    expect(unreported.label).toBe("No config release reported");
    expect(unreported.state).toBeNull();
  });
});

describe("ConfigReleaseBadge", () => {
  /** The badge shows the release link, its state and its delivery in English words. */
  test("renders the number as a link, the state and the delivery", () => {
    const html = markup(
      <ConfigReleaseBadge
        detail={
          {
            ...BASE,
            releaseNumber: 3,
            releaseState: "STALE",
            deliveredBy: "HOOK",
          } as SessionDetailResponse
        }
      />
    );
    expect(html).toContain('href="/rules?scope=repository%3Arepo-1&amp;release=3"');
    expect(html).toContain("Config release 3");
    expect(html).toContain("Stale");
    expect(html).toContain("Delivered by the SessionStart hook");
  });

  /** A session that reported no release gets no link to follow. */
  test("an unreported release renders no link and no state", () => {
    const html = markup(<ConfigReleaseBadge detail={BASE as SessionDetailResponse} />);
    expect(html).toContain("No config release reported");
    expect(html).not.toContain("href=");
  });
});
