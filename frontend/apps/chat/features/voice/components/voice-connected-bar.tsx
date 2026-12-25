"use client";

import type { ComponentType, ReactNode } from "react";
import { useTranslations } from "next-intl";
import {
  MonitorOff,
  MonitorUp,
  PhoneOff,
  Video,
  VideoOff,
  Volume2,
} from "lucide-react";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { cn } from "@oba/ui/lib/utils";
import { Tooltip, TooltipContent, TooltipProvider, TooltipTrigger } from "@oba/ui/sky/tooltip";
import { chatChannelPath } from "@/features/chat/lib/chat-route";
import { useVoiceSession } from "./voice-session-provider";

/**
 * The call the user is in, at the foot of the channel column above the user
 * panel, on every page: the channel, which opens the call's stage, whether
 * the call is up, and the camera, screen share and leave controls; the user
 * panel holds the microphone and deafen. Camera and screen share show only
 * when the call grants them, and screen share only where the browser can
 * share a screen. Shows nothing while the user is in no call.
 */
export function VoiceConnectedBar() {
  const t = useTranslations("voice");
  const session = useVoiceSession();
  if (!session.channel) return null;

  const status = t(session.state === "idle" ? "connecting" : session.state);
  const canShareScreen =
    session.canPublishScreen &&
    typeof navigator !== "undefined" &&
    typeof navigator.mediaDevices?.getDisplayMedia === "function";

  return (
    <TooltipProvider delayDuration={300}>
      <section
        aria-label={t("bar", { name: session.channel.name })}
        className="bg-chat-panel relative flex shrink-0 flex-col gap-1 py-2 pr-1.5 pl-3"
      >
        <span aria-hidden className="bg-chat-hairline absolute inset-x-0 top-0 h-px" />
        <div className="flex min-w-0 items-center gap-2 text-[12.5px]">
          <span
            aria-hidden
            className={cn(
              "size-[5px] shrink-0 rounded-full",
              session.state === "connected"
                ? "bg-chat-online shadow-chat-online"
                : "bg-chat-avatar-amber animate-pulse"
            )}
          />
          <span className="min-w-0 flex-1">
            <Link
              href={chatChannelPath(session.channel)}
              title={t("openStage")}
              className="text-chat-foreground block truncate font-semibold underline-offset-2 hover:underline"
            >
              {session.channel.name}
            </Link>
            <span className="text-chat-label block font-mono text-[9.5px] tracking-[0.1em] uppercase" role="status">
              {status}
            </span>
          </span>
        </div>
        {session.audioBlocked && (
          <button
            type="button"
            onClick={session.startAudio}
            className="text-chat-link flex items-center gap-1 text-xs underline-offset-2 hover:underline"
          >
            <Volume2 className="size-3.5" />
            {t("startAudio")}
          </button>
        )}
        <div className="flex items-center gap-1">
          {session.canPublishCamera && (
            <BarButton
              label={t("camera")}
              pressed={session.cameraOn}
              icon={session.cameraOn ? Video : VideoOff}
              onClick={session.toggleCamera}
              className={cn(session.cameraOn && "text-chat-link hover:text-chat-link")}
            />
          )}
          {canShareScreen && (
            <BarButton
              label={t("shareScreen")}
              pressed={session.screenSharing}
              icon={session.screenSharing ? MonitorOff : MonitorUp}
              onClick={session.toggleScreenShare}
              className={cn(session.screenSharing && "text-chat-link hover:text-chat-link")}
            />
          )}
          <BarButton
            label={t("leave")}
            icon={PhoneOff}
            onClick={session.leave}
            className="text-chat-alert hover:text-chat-alert ml-auto"
          />
        </div>
      </section>
    </TooltipProvider>
  );
}

interface BarButtonProps {
  label: string;
  icon: ComponentType<{ className?: string }>;
  onClick: () => void;
  /** Whether the control is switched on; undefined for a plain action. */
  pressed?: boolean;
  className?: string;
}

function BarButton({ label, icon: Icon, onClick, pressed, className }: BarButtonProps): ReactNode {
  return (
    <Tooltip>
      <TooltipTrigger asChild>
        <button
          type="button"
          aria-label={label}
          aria-pressed={pressed}
          onClick={onClick}
          className={cn(
            "text-chat-muted hover:bg-chat-hover hover:text-chat-foreground grid size-7 cursor-pointer place-items-center rounded-[2px]",
            className
          )}
        >
          <Icon className="size-4" />
        </button>
      </TooltipTrigger>
      <TooltipContent>{label}</TooltipContent>
    </Tooltip>
  );
}
