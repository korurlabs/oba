import {
  BookOpen,
  Building2,
  FileText,
  Link2,
  ScrollText,
  Ticket,
  User,
  type LucideIcon,
} from "lucide-react";

import { MentionEntityTypeSchema, type MentionEntityType } from "../schemas";

/** A type this client can name, or `OTHER` for one the server added later. */
export type MentionTypeName = MentionEntityType | "OTHER";

/** The name under which the icon and the translated text of a type are found. */
export function mentionTypeName(type: string): MentionTypeName {
  const known = MentionEntityTypeSchema.safeParse(type);
  return known.success ? known.data : "OTHER";
}

/** Icon of each mention type. A full record, so that a new type does not compile without one. */
export const MENTION_TYPE_ICONS: Record<MentionTypeName, LucideIcon> = {
  USER: User,
  TICKET: Ticket,
  COMPLIANCE_POLICY: ScrollText,
  RELATION: Building2,
  DOCUMENT: FileText,
  KALKAN_PAGE: BookOpen,
  OTHER: Link2,
};
