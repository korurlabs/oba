import { afterAll, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";

// The dialog's content sits in a portal that a static render leaves out, so the
// dialog shows it in place; the decision hook is replaced. The form body is real.
const actualDialog = { ...(await import("@oba/ui/sky/dialog")) };
const actualLessons = { ...(await import("../hooks/use-lessons")) };
const passthrough = ({ children }: { children?: ReactNode }) => <div>{children}</div>;

mock.module("@oba/ui/sky/dialog", () => ({
  ...actualDialog,
  Dialog: passthrough,
  DialogTrigger: ({ children }: { children: ReactNode }) => <>{children}</>,
  DialogContent: passthrough,
  DialogHeader: passthrough,
  DialogFooter: passthrough,
  DialogTitle: ({ children }: { children: ReactNode }) => <h2>{children}</h2>,
  DialogDescription: ({ children }: { children: ReactNode }) => <p>{children}</p>,
}));
mock.module("../hooks/use-lessons", () => ({
  ...actualLessons,
  useDecideLesson: () => ({ isPending: false, mutateAsync: async () => undefined }),
}));
afterAll(() => {
  mock.module("@oba/ui/sky/dialog", () => actualDialog);
  mock.module("../hooks/use-lessons", () => actualLessons);
});

const { LessonDecisionButtons } = await import("./lesson-decision-dialog");

describe("LessonDecisionButtons", () => {
  test("a proposed lesson: Approve with an optional reason, Reject with a required one", () => {
    const html = renderToStaticMarkup(<LessonDecisionButtons lessonId="l-1" status="PROPOSED" />);
    expect(html).toContain("<h2>Approve this lesson</h2>");
    expect(html).toContain("Reason (optional)");
    expect(html).toContain("<h2>Reject this lesson</h2>");
    expect(html).toContain("Why it is rejected");
    expect(html).not.toContain("Retire");
  });

  test("an approved lesson: Approve again restarts the count, Retire asks why", () => {
    const html = renderToStaticMarkup(<LessonDecisionButtons lessonId="l-1" status="APPROVED" />);
    expect(html).toContain("<h2>Approve this lesson again</h2>");
    expect(html).toContain("recurrence count starts again from zero");
    expect(html).toContain("<h2>Retire this lesson</h2>");
    expect(html).toContain("Why it is retired");
    expect(html).not.toContain("Reject");
  });

  test("the reason carries the server's length limit", () => {
    const html = renderToStaticMarkup(<LessonDecisionButtons lessonId="l-1" status="PROPOSED" />);
    expect(html.match(/maxLength="500"/g)).toHaveLength(2);
  });

  test("a rejected or retired lesson offers nothing", () => {
    expect(renderToStaticMarkup(<LessonDecisionButtons lessonId="l-1" status="REJECTED" />)).toBe(
      ""
    );
    expect(renderToStaticMarkup(<LessonDecisionButtons lessonId="l-1" status="RETIRED" />)).toBe(
      ""
    );
  });
});
