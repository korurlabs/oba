import { afterEach, describe, expect, test } from "bun:test";
import { cleanup, renderLive } from "@oba/shared/testing/live-render";
import { PersonName } from "./person-name";

afterEach(cleanup);

const render = (user: { id: string; displayName: string | null } | null) =>
  renderLive(<PersonName user={user} unknownLabel="Unknown" />);

/** The colour class on the initials of a person with this id. */
async function colourOf(id: string): Promise<string | undefined> {
  const screen = await render({ id, displayName: "Ada Lovelace" });
  const classes = screen.byText("AL")?.attribute("className") ?? "";
  await cleanup();
  return /bg-person-\d/.exec(classes)?.[0];
}

describe("PersonName", () => {
  test("shows the initials and the first name, with the full name on hover", async () => {
    const screen = await render({ id: "user-1", displayName: " Ada Lovelace " });
    expect(screen.text()).toBe("ALAda");
    expect(screen.byAttribute("title", "Ada Lovelace")).toHaveLength(1);
  });

  test("a person keeps one colour, and people get different ones", async () => {
    expect(await colourOf("user-1")).toBeDefined();
    expect(await colourOf("user-1")).toBe(await colourOf("user-1"));
    expect(await colourOf("user-2")).not.toBe(await colourOf("user-1"));
  });

  test.each([null, { id: "user-1", displayName: null }, { id: "user-1", displayName: "  " }])(
    "nobody recorded, or a person without a name, is a dash: %p",
    async (user) => {
      const screen = await render(user);
      expect(screen.text()).toBe("-");
      expect(screen.byAttribute("title", "Unknown")).toHaveLength(1);
    }
  );
});
