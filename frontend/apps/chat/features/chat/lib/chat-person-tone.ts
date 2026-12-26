/** The classes of a person's colour: the avatar's fill with its initials, and the name beside it. */
export interface ChatPersonTone {
  avatar: string;
  name: string;
}

/** Amber has no shade that reads as text on both themes, so its people take the teal name. */
const TONES: readonly ChatPersonTone[] = [
  { avatar: "bg-chat-avatar-blue text-chat-ink", name: "text-chat-name-blue" },
  { avatar: "bg-chat-avatar-teal text-chat-ink", name: "text-chat-name-teal" },
  { avatar: "bg-chat-avatar-amber text-chat-ink", name: "text-chat-name-teal" },
  { avatar: "bg-chat-avatar-violet text-chat-ink", name: "text-chat-name-violet" },
  { avatar: "bg-chat-avatar-coral text-chat-ink", name: "text-chat-name-coral" },
];

/**
 * The colour of a person in Chat. It follows from the user id alone, so the
 * same person has the same colour on every page and for every reader.
 */
export function chatPersonTone(userId: string): ChatPersonTone {
  let hash = 0;
  for (const character of userId) hash = (hash * 31 + character.charCodeAt(0)) >>> 0;
  // The remainder is always an index of the list.
  return TONES[hash % TONES.length] as ChatPersonTone;
}
