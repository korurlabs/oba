import { afterEach, describe, expect, test } from "bun:test";
import { otakRelationUrl } from "./otak-links";

const originalOtakUrl = process.env.OTAK_URL;

afterEach(() => {
  if (originalOtakUrl === undefined) delete process.env.OTAK_URL;
  else process.env.OTAK_URL = originalOtakUrl;
});

describe("Otak links", () => {
  test("point at the relation page of the configured Otak origin", () => {
    process.env.OTAK_URL = "https://otak.example.test";
    expect(otakRelationUrl("r 1")).toBe("https://otak.example.test/relations/r%201");
  });
});
