import { createParser, parseAsString } from "nuqs/server";
import { mondayOfDateOnly } from "@oba/shared/lib/date-only";
import { dateOnlySchema } from "@oba/shared/lib/date-schemas";

/** The week by any of its days; a value that is no day counts as absent. */
const parseAsWeek = createParser({
  parse: (value) => {
    const day = dateOnlySchema.safeParse(value);
    return day.success ? mondayOfDateOnly(day.data) : null;
  },
  serialize: (monday: string) => monday,
});

/** What the calendar shows, kept in the URL so a link opens the same week and event. */
export const calendarParams = { week: parseAsWeek, event: parseAsString };
