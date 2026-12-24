import { CHAT_MARK_BOX, ChatMark } from "@oba/shared/components/app-marks/chat-mark";

export type ChatLogoProps = {
  className?: string;
};

/** The Korur blue of the Otak and Aru wordmarks, so the apps read as one family. */
const LOGO_BLUE = "#2f8fe9";

/**
 * The Chat wordmark, the shared speech bubble mark beside the name, shown at
 * the start of the top bar. It follows the Aru wordmark: the same height, the
 * same blue and a semibold serif name. The bubbles are wider than Aru's
 * folder, so the name starts further right with the same gap.
 */
export function ChatLogo({ className = "h-5 w-auto" }: ChatLogoProps) {
  return (
    <svg
      xmlns="http://www.w3.org/2000/svg"
      viewBox="0 0 545 164"
      width={545}
      height={164}
      role="img"
      aria-label="Chat"
      className={className}
    >
      <ChatMark {...CHAT_MARK_BOX} />
      <text
        x={225}
        y={135}
        fill={LOGO_BLUE}
        fontFamily="Georgia, 'Times New Roman', serif"
        fontSize={128}
        fontWeight={600}
      >
        Chat
      </text>
    </svg>
  );
}
