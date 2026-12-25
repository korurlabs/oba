"use client";

import type { ComponentType } from "react";
import { useTranslations } from "next-intl";
import { HeadphoneOff, Headphones, Mic, MicOff, Settings2 } from "lucide-react";
import { ACCOUNT_LINKS } from "@oba/shared/constants/apps";
import { useGetMe } from "@oba/shared/features/users/hooks/use-get-me";
import { cn } from "@oba/ui/lib/utils";
import { useVoiceSession } from "@/features/voice/components/voice-session-provider";
import { useChatPresence } from "../hooks/use-chat-presence";
import { chatUserName } from "../lib/chat-direct";
import { ChatUserAvatar } from "./chat-user-avatar";

const TOOL =
  "text-chat-muted grid size-7 shrink-0 place-items-center rounded-[2px] hover:bg-chat-hover hover:text-chat-foreground";

/**
 * The reader at the foot of the channel column: who they are, whether the
 * others see them online, their microphone and sound in the voice call they
 * are in, and their profile. Outside a call there is nothing to mute, so both
 * switches rest and say why. Nothing else mutes the call, so the switches stay
 * while the reader's name is loading or could not be loaded.
 */
export function ChatUserPanel() {
  const t = useTranslations("voice");
  const tCommon = useTranslations("common");
  const tPresence = useTranslations("presence");
  const me = useGetMe().data?.data;
  const online = useChatPresence()(me?.id);
  const voice = useVoiceSession();
  const user = me && {
    firstName: me.profile?.firstName ?? undefined,
    lastName: me.profile?.lastName ?? undefined,
    email: me.email,
  };
  const name = user && chatUserName(user);
  const inCall = voice.channel !== null;

  return (
    <div className="bg-chat-panel relative flex h-[52px] shrink-0 items-center gap-2 pr-1.5 pl-2.5 [--chat-surface:var(--chat-panel)]">
      <span aria-hidden className="bg-chat-hairline absolute inset-x-0 top-0 h-px" />
      {user && (
        <ChatUserAvatar
          userId={me.id}
          user={user}
          showName={false}
          avatarClassName="size-7"
          fallbackClassName="text-[10.5px]"
        />
      )}
      <span className="flex min-w-0 flex-1 flex-col leading-[1.3]">
        <span title={name} className="text-chat-foreground truncate text-[12.5px] font-semibold">
          {name}
        </span>
        {online !== undefined && (
          <span className="text-chat-label font-mono text-[9.5px] tracking-[0.1em] uppercase">
            {tPresence(online ? "online" : "offline")}
          </span>
        )}
      </span>
      <VoiceSwitch
        label={t("mute")}
        icon={inCall && voice.micMuted ? MicOff : Mic}
        inCall={inCall}
        pressed={voice.micMuted}
        onClick={voice.toggleMic}
      />
      <VoiceSwitch
        label={t("deafen")}
        icon={inCall && voice.deafened ? HeadphoneOff : Headphones}
        inCall={inCall}
        pressed={voice.deafened}
        onClick={voice.toggleDeafen}
      />
      <a href={ACCOUNT_LINKS.profile} aria-label={tCommon("profile")} title={tCommon("profile")} className={TOOL}>
        <Settings2 className="size-4" strokeWidth={1.7} />
      </a>
    </div>
  );
}

function VoiceSwitch({
  label,
  icon: Icon,
  inCall,
  pressed,
  onClick,
}: {
  label: string;
  icon: ComponentType<{ className?: string; strokeWidth?: number }>;
  inCall: boolean;
  pressed: boolean;
  onClick: () => void;
}) {
  const t = useTranslations("voice");
  return (
    <button
      type="button"
      aria-label={label}
      aria-pressed={inCall ? pressed : undefined}
      // Not `disabled`: the button stays in the tab order, so its reason can be read.
      aria-disabled={!inCall}
      title={inCall ? label : t("onlyInCall", { action: label })}
      onClick={inCall ? onClick : undefined}
      className={cn(
        TOOL,
        "cursor-pointer",
        !inCall && "hover:text-chat-muted cursor-default hover:bg-transparent",
        inCall && pressed && "text-chat-alert hover:text-chat-alert",
      )}
    >
      <Icon className="size-4" strokeWidth={1.7} />
    </button>
  );
}
