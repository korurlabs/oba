import { afterAll, afterEach, beforeAll, describe, expect, test } from "bun:test";
import { GlobalRegistrator } from "@happy-dom/global-registrator";
import { act, useState } from "react";
import { createRoot, type Root } from "react-dom/client";
import { NextIntlClientProvider } from "next-intl";
import en from "@/locales/en.json";

// A paste needs a real document: the caret, the selection and the clipboard data of the event.
GlobalRegistrator.register();

const { RecipientField } = await import("./recipient-field");

const actGlobal = globalThis as { IS_REACT_ACT_ENVIRONMENT?: boolean };
const previousActEnvironment = actGlobal.IS_REACT_ACT_ENVIRONMENT;
let root: Root;

beforeAll(() => {
  actGlobal.IS_REACT_ACT_ENVIRONMENT = true;
});
afterEach(async () => {
  await act(async () => root.unmount());
  document.body.replaceChildren();
});
afterAll(async () => {
  actGlobal.IS_REACT_ACT_ENVIRONMENT = previousActEnvironment;
  await GlobalRegistrator.unregister();
});

function Field({ typed }: { typed: string }) {
  const [chips, setChips] = useState<string[]>([]);
  const [text, setText] = useState(typed);
  return (
    <RecipientField
      name="to"
      value={chips}
      onChange={setChips}
      onBlur={() => undefined}
      text={text}
      onTextChange={setText}
    />
  );
}

async function renderField(typed: string): Promise<HTMLInputElement> {
  const container = document.createElement("div");
  document.body.appendChild(container);
  root = createRoot(container);
  await act(async () =>
    root.render(
      <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
        <Field typed={typed} />
      </NextIntlClientProvider>
    )
  );
  const input = document.querySelector("input");
  if (!input) throw new Error("The field has no input");
  return input;
}

/** The chips by their remove buttons, and what stands in the field. */
const shown = () => ({
  chips: [...document.querySelectorAll("button")].map((button) =>
    (button.getAttribute("aria-label") ?? "").replace(/^Remove /, "")
  ),
  text: document.querySelector("input")?.value,
});

/** Pastes as the browser does, with the selection in the field; true when the field took it over. */
async function paste(input: HTMLInputElement, text: string, from: number, to = from) {
  input.setSelectionRange(from, to);
  const clipboardData = new DataTransfer();
  clipboardData.setData("text/plain", text);
  const event = new ClipboardEvent("paste", { bubbles: true, cancelable: true, clipboardData });
  await act(async () => void input.dispatchEvent(event));
  return event.defaultPrevented;
}

describe("a paste in an address row", () => {
  test("completes the typed text at the caret into one address", async () => {
    const input = await renderField("mert");
    expect(await paste(input, "@korur.example", 4)).toBe(true);
    expect(shown()).toEqual({ chips: ["mert@korur.example"], text: "" });
  });

  test("takes the place of the selected text", async () => {
    const input = await renderField("mert@old.example");
    expect(await paste(input, "korur", 5, 8)).toBe(true);
    expect(shown()).toEqual({ chips: ["mert@korur.example"], text: "" });
  });

  test("of a list gives a chip for each address", async () => {
    const input = await renderField("");
    expect(await paste(input, "mert@korur.example; Selin <selin@korur.example>", 0)).toBe(true);
    expect(shown().chips).toEqual(["mert@korur.example", "selin@korur.example"]);
  });

  test("of part of an address is left to the browser", async () => {
    const input = await renderField("mert");
    expect(await paste(input, "@korur", 4)).toBe(false);
    expect(shown()).toEqual({ chips: [], text: "mert" });
  });
});
