import { describe, expect, test } from "bun:test";
import { MentionEntityTypeSchema } from "../features/mentions/schemas";
import {
  FENCED_CODE_PATTERN,
  INLINE_CODE_PATTERN,
  MENTION_TOKEN_PATTERN,
  matchMentionTokenAt,
  parseMentions,
  replaceMentions,
  tokenizeMentions,
  type MentionToken,
  type MentionTokenTarget,
  type MentionTokenTargetType,
} from "./mention-tokens";

const USER_ID: string = "3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6b";
const SECOND_USER_ID: string = "7c9d0e1f-2a3b-4c5d-8e6f-7a8b9c0d1e2f";
const TICKET_ID: string = "a1b2c3d4-e5f6-4a7b-8c9d-0e1f2a3b4c5d";
const SECOND_TICKET_ID: string = "b2c3d4e5-f6a7-4b8c-9d0e-1f2a3b4c5d6e";
const POLICY_ID: string = "c3d4e5f6-a7b8-4c9d-8e1f-2a3b4c5d6e7f";

// The token forms as they appear in stored text.
function userToken(userId: string): string {
  return `<@${userId}>`;
}

function entityToken(type: MentionTokenTargetType, entityId: string): string {
  return `<#${type.toLowerCase()}:${entityId}>`;
}

function legacyTicketToken(ticketId: string): string {
  return `<#${ticketId}>`;
}

function user(id: string): MentionTokenTarget {
  return { kind: "user", id };
}

function ticket(id: string): MentionTokenTarget {
  return { kind: "entity", type: "TICKET", id };
}

const EVERYONE: MentionTokenTarget = { kind: "broadcast", audience: "everyone" };
const HERE: MentionTokenTarget = { kind: "broadcast", audience: "here" };

function targetsOf(text: string): MentionTokenTarget[] {
  return tokenizeMentions(text).map((token: MentionToken) => token.target);
}

function writtenTokensOf(text: string): string[] {
  return tokenizeMentions(text).map((token: MentionToken) => text.slice(token.start, token.end));
}

describe("the exported patterns", () => {
  // The literals are written out, because the server reads the same grammar and
  // a change here has to be made there too.
  const uuid: string =
    "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}";

  test("the fenced code pattern has the expected source and no flags", () => {
    expect(FENCED_CODE_PATTERN.source).toBe("```[\\s\\S]*?(?:```|$)");
    expect(FENCED_CODE_PATTERN.flags).toBe("");
  });

  test("the inline code pattern has the expected source and no flags", () => {
    expect(INLINE_CODE_PATTERN.source).toBe("`[^`\\n]+`");
    expect(INLINE_CODE_PATTERN.flags).toBe("");
  });

  test("the mention token pattern has the expected source and no flags", () => {
    expect(MENTION_TOKEN_PATTERN.source).toBe(
      `<@(everyone|here|${uuid})>|<#([a-z_]{1,32}):(${uuid})>|<#(${uuid})>`
    );
    expect(MENTION_TOKEN_PATTERN.flags).toBe("");
  });
});

describe("tokenizeMentions", () => {
  test("users, everyone, here and a ticket in its older form are read in text order", () => {
    const text: string =
      `Hi ${userToken(USER_ID)} and ${userToken(SECOND_USER_ID)}` +
      ` <@everyone> \`\n<@here>\` see ${legacyTicketToken(TICKET_ID)}`;

    expect(targetsOf(text)).toEqual([
      user(USER_ID),
      user(SECOND_USER_ID),
      EVERYONE,
      HERE,
      ticket(TICKET_ID),
    ]);
  });

  test("a repeated mention is returned each time", () => {
    const text: string =
      userToken(USER_ID) +
      userToken(USER_ID) +
      legacyTicketToken(TICKET_ID) +
      legacyTicketToken(TICKET_ID);

    expect(targetsOf(text)).toEqual([
      user(USER_ID),
      user(USER_ID),
      ticket(TICKET_ID),
      ticket(TICKET_ID),
    ]);
  });

  test("a malformed token is plain text", () => {
    expect(tokenizeMentions("<@not-a-uuid> <#123> <@Everyone> <@ here> <@`x`here>")).toEqual([]);
  });

  test("a token inside inline code is plain text", () => {
    expect(tokenizeMentions(`\`${userToken(USER_ID)}\` and \`<@everyone>\``)).toEqual([]);
  });

  test("a token inside a fenced block with a language is plain text, and one after it is read", () => {
    const text: string = `\`\`\`java\n${legacyTicketToken(TICKET_ID)}\n\`\`\`\n<@here>`;

    expect(tokenizeMentions(text)).toEqual([{ start: 52, end: 59, target: HERE }]);
  });

  test("a fenced block that is never closed runs to the end of the text", () => {
    expect(tokenizeMentions(`look\n\`\`\`\n${userToken(USER_ID)}`)).toEqual([]);
  });

  test("an empty text has no mentions", () => {
    expect(tokenizeMentions("")).toEqual([]);
  });

  test("older ticket tokens and typed policy tokens between users keep the order of the text", () => {
    const text: string =
      legacyTicketToken(TICKET_ID) +
      userToken(USER_ID) +
      entityToken("COMPLIANCE_POLICY", POLICY_ID) +
      userToken(SECOND_USER_ID) +
      legacyTicketToken(SECOND_TICKET_ID);

    expect(targetsOf(text)).toEqual([
      ticket(TICKET_ID),
      user(USER_ID),
      { kind: "entity", type: "COMPLIANCE_POLICY", id: POLICY_ID },
      user(SECOND_USER_ID),
      ticket(SECOND_TICKET_ID),
    ]);
  });

  test("the older and the typed form of one ticket give equal targets", () => {
    const text: string = `${legacyTicketToken(TICKET_ID)} ${entityToken("TICKET", TICKET_ID)}`;

    expect(targetsOf(text)).toEqual([ticket(TICKET_ID), ticket(TICKET_ID)]);
  });

  test.each([
    "user",
    "nosuch",
    "TICKET",
    "Ticket",
    "compliance-policy",
    "constructor",
    "__proto__",
  ])("a token of the type name %s is plain text", (typeName: string) => {
    expect(tokenizeMentions(`<#${typeName}:${TICKET_ID}>`)).toEqual([]);
  });

  test.each(MentionEntityTypeSchema.options.filter((type) => type !== "USER"))(
    "a token of the entity type %s is read under its lowercase name",
    (type: MentionTokenTargetType) => {
      expect(targetsOf(`<#${type.toLowerCase()}:${TICKET_ID}>`)).toEqual([
        { kind: "entity", type, id: TICKET_ID },
      ]);
    }
  );

  test.each([
    "<#ticket:123>",
    "<#ticket: 3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6b>",
    "<#ticket:3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6b",
    "<#ticket:3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6>",
  ])("the token %s with a malformed ID or no closing bracket is plain text", (text: string) => {
    expect(tokenizeMentions(text)).toEqual([]);
  });

  test("an ID written in uppercase names the same user or ticket", () => {
    const text: string =
      "<@3F2B8C1E-5D4A-4E6F-9A7B-1C2D3E4F5A6B> <#ticket:A1B2C3D4-E5F6-4A7B-8C9D-0E1F2A3B4C5D>";

    expect(targetsOf(text)).toEqual([user(USER_ID), ticket(TICKET_ID)]);
  });

  test("a typed token inside inline or fenced code is plain text", () => {
    const token: string = entityToken("TICKET", TICKET_ID);

    expect(tokenizeMentions(`\`${token}\` and\n\`\`\`\n${token}\n\`\`\``)).toEqual([]);
  });

  test("inline code after a fenced block does not hide the mentions around it", () => {
    const text: string =
      `\`\`\`\ncode\n\`\`\` ${userToken(USER_ID)}` + ` \`x\` ${userToken(SECOND_USER_ID)}`;

    expect(targetsOf(text)).toEqual([user(USER_ID), user(SECOND_USER_ID)]);
  });

  test("an inline span around a fenced block hides a token after the block", () => {
    // The block's newlines are blanked with it, so the outer backticks end up on one line.
    const text: string = `\`see \`\`\`\ncode\n\`\`\` ${userToken(USER_ID)} \` <@here>`;

    expect(targetsOf(text)).toEqual([HERE]);
  });

  test("100,000 entity tokens are all read in text order", () => {
    const ids: string[] = [];
    for (let index: number = 1; index <= 100_000; index++) {
      ids.push(`00000000-0000-0000-0000-${index.toString(16).padStart(12, "0")}`);
    }
    const text: string = ids.map((id: string) => entityToken("TICKET", id)).join("");

    const targets: MentionTokenTarget[] = targetsOf(text);

    expect(targets).toHaveLength(100_000);
    expect(targets).toEqual(ids.map(ticket));
  }, 10_000);

  test("code is skipped and each token form is returned as written", () => {
    const text: string =
      "run `<@here>` then ```java\nrun();\n```" +
      ` ask ${userToken(USER_ID)}` +
      ` or <@everyone> or <@here> about ${legacyTicketToken(TICKET_ID)}` +
      ` and ${entityToken("TICKET", TICKET_ID)} today\n` +
      "```\nrest <@here>";

    expect(targetsOf(text)).toEqual([
      user(USER_ID),
      EVERYONE,
      HERE,
      ticket(TICKET_ID),
      ticket(TICKET_ID),
    ]);
    expect(writtenTokensOf(text)).toEqual([
      "<@3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6b>",
      "<@everyone>",
      "<@here>",
      "<#a1b2c3d4-e5f6-4a7b-8c9d-0e1f2a3b4c5d>",
      "<#ticket:a1b2c3d4-e5f6-4a7b-8c9d-0e1f2a3b4c5d>",
    ]);
  });

  test("mentions side by side and at both ends have exact bounds", () => {
    const text: string = `${userToken(USER_ID)}<@here> <#123> ${legacyTicketToken(TICKET_ID)}`;

    const tokens: MentionToken[] = tokenizeMentions(text);

    expect(tokens.map((token: MentionToken) => token.target)).toEqual([
      user(USER_ID),
      HERE,
      ticket(TICKET_ID),
    ]);
    expect(tokens[0]?.start).toBe(0);
    expect(tokens[1]?.start).toBe(tokens[0]?.end);
    expect(tokens[2]?.end).toBe(text.length);
  });

  test("a token of an unknown type matches the pattern but is not a mention", () => {
    const token: string = `<#nosuch:${TICKET_ID}>`;
    const text: string = `see ${token} now`;

    expect(MENTION_TOKEN_PATTERN.exec(text)?.[0]).toBe(token);
    expect(tokenizeMentions(text)).toEqual([]);
  });

  test("both ticket forms give one target, also at the ends and side by side", () => {
    const legacy: string = legacyTicketToken(TICKET_ID);
    const typed: string = entityToken("TICKET", TICKET_ID);
    const text: string = `${legacy}${typed} blocks ${legacy} and ${typed}`;

    expect(targetsOf(text)).toEqual([
      ticket(TICKET_ID),
      ticket(TICKET_ID),
      ticket(TICKET_ID),
      ticket(TICKET_ID),
    ]);
    expect(writtenTokensOf(text)).toEqual([legacy, typed, legacy, typed]);
  });

  test("uppercase IDs are lowercased in the target and kept as written in the text", () => {
    const text: string =
      "<@3F2B8C1E-5D4A-4E6F-9A7B-1C2D3E4F5A6B> took <#A1B2C3D4-E5F6-4A7B-8C9D-0E1F2A3B4C5D>" +
      " or <#ticket:A1B2C3D4-E5F6-4A7B-8C9D-0E1F2A3B4C5D> over";

    expect(targetsOf(text)).toEqual([user(USER_ID), ticket(TICKET_ID), ticket(TICKET_ID)]);
    expect(writtenTokensOf(text)).toEqual([
      "<@3F2B8C1E-5D4A-4E6F-9A7B-1C2D3E4F5A6B>",
      "<#A1B2C3D4-E5F6-4A7B-8C9D-0E1F2A3B4C5D>",
      "<#ticket:A1B2C3D4-E5F6-4A7B-8C9D-0E1F2A3B4C5D>",
    ]);
  });

  test("a user and a ticket are found beside a malformed token", () => {
    const text: string = `ask ${userToken(USER_ID)} about ${legacyTicketToken(TICKET_ID)} <#123>`;

    expect(targetsOf(text)).toEqual([user(USER_ID), ticket(TICKET_ID)]);
  });

  test("only the tokens outside code are returned, at their positions", () => {
    const token: string = entityToken("TICKET", TICKET_ID);
    const inlineCode: string = `\`${token} <@here>\``;
    const fencedCode: string = `\`\`\`java\n${token}\n\`\`\``;
    const unclosedFence: string = `\`\`\`\n${token} <@everyone>`;
    const text: string = `${inlineCode} ${token}\n${fencedCode}\n${token}\n${unclosedFence}`;

    expect(tokenizeMentions(text)).toEqual([
      { start: 57, end: 103, target: ticket(TICKET_ID) },
      { start: 163, end: 209, target: ticket(TICKET_ID) },
    ]);
  });

  test("everyone and here are broadcast targets", () => {
    expect(targetsOf("Hi <@everyone> and <@here>!")).toEqual([EVERYONE, HERE]);
  });

  test("a second call with the same text gives the same result", () => {
    const text: string = `a ${userToken(USER_ID)} b <@here>`;
    const expected: MentionToken[] = [
      { start: 2, end: 41, target: user(USER_ID) },
      { start: 44, end: 51, target: HERE },
    ];

    expect(tokenizeMentions(text)).toEqual(expected);
    expect(tokenizeMentions(text)).toEqual(expected);
  });
});

describe("matchMentionTokenAt", () => {
  const forms: [string, string, MentionTokenTarget][] = [
    ["a user", userToken(USER_ID), user(USER_ID)],
    ["everyone", "<@everyone>", EVERYONE],
    ["here", "<@here>", HERE],
    ["a typed ticket", entityToken("TICKET", TICKET_ID), ticket(TICKET_ID)],
    ["an older ticket", legacyTicketToken(TICKET_ID), ticket(TICKET_ID)],
  ];

  test.each(forms)(
    "reads the token of %s only at its exact position",
    (_form: string, token: string, target: MentionTokenTarget) => {
      const text: string = `ab ${token} cd`;

      expect(matchMentionTokenAt(text, 3)).toEqual({ start: 3, end: 3 + token.length, target });
      expect(matchMentionTokenAt(text, 2)).toBeNull();
      expect(matchMentionTokenAt(text, 4)).toBeNull();
      expect(matchMentionTokenAt(text, text.length)).toBeNull();
    }
  );

  test.each([-1, Number.NaN, 0.5])("gives null at the position %p", (position: number) => {
    expect(matchMentionTokenAt("<@here>", position)).toBeNull();
  });

  test.each(["nosuch", "constructor", "__proto__"])(
    "gives null for the type name %s",
    (typeName: string) => {
      expect(matchMentionTokenAt(`<#${typeName}:${TICKET_ID}>`, 0)).toBeNull();
    }
  );

  test("reads a token inside backticks, because code is its caller's concern", () => {
    expect(matchMentionTokenAt("`<@here>`", 1)).toEqual({ start: 1, end: 8, target: HERE });
  });

  test("a second call gives the same result, also after a null", () => {
    const text: string = "<@here> and more";
    const expected: MentionToken = { start: 0, end: 7, target: HERE };

    expect(matchMentionTokenAt(text, 0)).toEqual(expected);
    expect(matchMentionTokenAt(text, 0)).toEqual(expected);
    expect(matchMentionTokenAt(text, 8)).toBeNull();
    expect(matchMentionTokenAt(text, 8)).toBeNull();
    expect(matchMentionTokenAt(text, 0)).toEqual(expected);
  });
});

describe("parseMentions", () => {
  test("gives each target once, in text order, over both ticket forms and letter cases", () => {
    const text: string =
      entityToken("TICKET", SECOND_TICKET_ID) +
      userToken(SECOND_USER_ID) +
      legacyTicketToken(TICKET_ID) +
      entityToken("KALKAN_PAGE", POLICY_ID) +
      userToken(USER_ID.toUpperCase()) +
      legacyTicketToken(SECOND_TICKET_ID.toUpperCase()) +
      `<#ticket:${TICKET_ID.toUpperCase()}>` +
      userToken(USER_ID) +
      "<@here>";

    expect(parseMentions(text)).toEqual({
      userIds: [SECOND_USER_ID, USER_ID],
      mentionsEveryone: false,
      mentionsHere: true,
      entities: [
        { type: "TICKET", id: SECOND_TICKET_ID },
        { type: "TICKET", id: TICKET_ID },
        { type: "KALKAN_PAGE", id: POLICY_ID },
      ],
    });
  });

  test("keeps items of different types apart when they share one ID", () => {
    const text: string = entityToken("DOCUMENT", TICKET_ID) + legacyTicketToken(TICKET_ID);

    expect(parseMentions(text).entities).toEqual([
      { type: "DOCUMENT", id: TICKET_ID },
      { type: "TICKET", id: TICKET_ID },
    ]);
  });

  test("skips tokens inside code", () => {
    const tokens: string = `${userToken(USER_ID)}<@here>${entityToken("TICKET", TICKET_ID)}`;

    expect(parseMentions(`\`${tokens}\` <@everyone>\n\`\`\`\n${tokens}\n\`\`\``)).toEqual({
      userIds: [],
      mentionsEveryone: true,
      mentionsHere: false,
      entities: [],
    });
  });
});

describe("replaceMentions", () => {
  test("passes each target with its token as written", () => {
    const upperToken: string = `<#ticket:${TICKET_ID.toUpperCase()}>`;
    const seen: [MentionTokenTarget, string][] = [];

    const result: string = replaceMentions(
      `a ${upperToken}${legacyTicketToken(TICKET_ID)} b <@here>`,
      (target: MentionTokenTarget, token: string) => {
        seen.push([target, token]);
        return `[${seen.length}]`;
      }
    );

    expect(result).toBe("a [1][2] b [3]");
    expect(seen).toEqual([
      [ticket(TICKET_ID), upperToken],
      [ticket(TICKET_ID), legacyTicketToken(TICKET_ID)],
      [HERE, "<@here>"],
    ]);
  });

  test("keeps code, a cut token and the tokens the callback returns", () => {
    const token: string = entityToken("KALKAN_PAGE", POLICY_ID);
    const cutToken: string = token.slice(0, -5);
    const text = (item: string): string =>
      `${userToken(USER_ID)} ${item} \`${token}\`\n\`\`\`\n${token}\n\`\`\` ${cutToken}`;

    const result: string = replaceMentions(
      text(token),
      (target: MentionTokenTarget, written: string) => (target.kind === "entity" ? "#x" : written)
    );

    expect(result).toBe(text("#x"));
  });
});
