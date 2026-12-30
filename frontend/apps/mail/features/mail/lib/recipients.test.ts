import { describe, expect, test } from "bun:test";
import { SAMPLE_MAILS } from "../__tests__/sample-mails";
import { mailSchema, type Mail } from "../schemas";
import { addAddresses, recipientsOf, replyPeopleOf } from "./recipients";

const mail = SAMPLE_MAILS[0] as Mail;
const kerem = { name: "Kerem", organization: null, address: "kerem@korur.example" };
const mert = { name: "Mert", organization: null, address: "mert@korur.example" };

describe("addAddresses", () => {
  test("splits at commas, semicolons and spaces, and keeps the address of a named one", () => {
    expect(
      addAddresses([], "a@x.example; Mert Yılmaz <m@x.example>, b@x.example c@x.example")
    ).toEqual(["a@x.example", "m@x.example", "b@x.example", "c@x.example"]);
  });

  test("keeps an address once, in any spelling of capitals", () => {
    expect(addAddresses(["a@x.example"], "A@X.example, a@x.example")).toEqual(["a@x.example"]);
  });
});

describe("recipientsOf", () => {
  test("falls back on the contact of a sent mail when the server gives no lists", () => {
    expect(recipientsOf({ ...mail, isOutgoing: true })).toEqual({ to: [mail.contact], cc: [] });
    expect(recipientsOf(mail)).toEqual({ to: [], cc: [] });
  });
});

describe("replyPeopleOf", () => {
  test("offers no reply to all without one, or when it reaches the same people", () => {
    expect(replyPeopleOf(mail)).toEqual({ replyTo: [mail.contact], all: null });
    const same = { ...mail, replyTo: [kerem], replyAll: { to: [kerem], cc: [] } };
    expect(replyPeopleOf(same).all).toBeNull();
  });

  test("offers everybody of the reply to all when that is more", () => {
    const more = { ...mail, replyTo: [kerem], replyAll: { to: [kerem], cc: [mert] } };
    expect(replyPeopleOf(more)).toEqual({ replyTo: [kerem], all: [kerem, mert] });
  });
});

describe("the mail schema", () => {
  test("takes one reply address as a list, and missing lists as missing", () => {
    const parsed = mailSchema.parse({ ...mail, replyTo: { name: "", address: "desk@x.example" } });
    expect(parsed.replyTo).toEqual([
      { name: "desk@x.example", organization: null, address: "desk@x.example" },
    ]);
    expect(mailSchema.parse(mail).to).toBeUndefined();
  });
});
