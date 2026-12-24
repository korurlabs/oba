import { describe, expect, test } from "bun:test";
import { contactLabel, initialsOf } from "./contact";

describe("contact", () => {
  test("names the organization of a customer, and only the name of a colleague", () => {
    const address = "selin@atlaslojistik.example";
    expect(contactLabel({ name: "Selin Aksoy", organization: "Atlas Lojistik", address })).toBe(
      "Selin Aksoy, Atlas Lojistik"
    );
    expect(contactLabel({ name: "Elif Şahin", organization: null, address })).toBe("Elif Şahin");
  });

  test("takes the first and last initial, one of a single word, an @ of an address", () => {
    expect(initialsOf("Ayşe Nur Öztürk")).toBe("AÖ");
    expect(initialsOf("Relations")).toBe("R");
    expect(initialsOf("selin@atlaslojistik.example")).toBe("@");
  });
});
