import type { SelectOption } from "@oba/shared/features/form";
import { MemberPositionSchema, type MemberPosition } from "../schemas";

/** Translates a position in the shared `memberPositions` messages. */
type PositionTranslationFn = (key: MemberPosition) => string;

/**
 * The positions that are known by their abbreviation, such as CISO. A list
 * names them by it, so a row with several positions stays short; every other
 * position is listed by its full name.
 */
const ABBREVIATED_POSITIONS: ReadonlySet<MemberPosition> = new Set<MemberPosition>([
  "CEO",
  "CTO",
  "COO",
  "CFO",
  "CISO",
  "DPO",
]);

/** The name of a position in a list: its abbreviation, or else its full name. */
export function memberPositionShortLabel(position: MemberPosition, t: PositionTranslationFn) {
  return ABBREVIATED_POSITIONS.has(position) ? position : t(position);
}

/** A person's positions for a list cell, comma-separated; "" when they hold none. */
export function formatMemberPositions(
  positions: readonly MemberPosition[],
  t: PositionTranslationFn
): string {
  return positions.map((position) => memberPositionShortLabel(position, t)).join(", ");
}

/** Every position with its full name, in the order the backend lists them. */
export function memberPositionOptions(t: PositionTranslationFn): SelectOption[] {
  return MemberPositionSchema.options.map((position) => ({ value: position, label: t(position) }));
}
