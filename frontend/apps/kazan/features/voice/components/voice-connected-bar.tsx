"use client";

import type { ComponentType, ReactNode } from "react";
import { useTranslations } from "next-intl";
import {
  Headphones,
  HeadphoneOff,
  Mic,
  MicOff,
  MonitorOff,
  MonitorUp,
  PhoneOff,
  Video,
  VideoOff,
  Volume2,
} from "lucide-react";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { cn } from "@oba/ui/lib/utils";
import { Tooltip, TooltipContent, TooltipProvider, TooltipTrigger } from "@/components/ui/tooltip";
import { chatChannelPath } from "@/features/chat/lib/chat-route";
import { useVoiceSession } from "./voice-session-provider";

/**
 * The call the user is in, at the foot of the menu, on every page: the
 * channel, which opens the call's stage, whether the call is up, and the
 * microphone, deafen, camera, screen share and leave controls. Camera and
 * screen share show only when the call grants them, and screen share only
 * where the browser can share a screen. Shows nothing while the user is in
 * no call. In the collapsed menu only the controls remain.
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
        className="bg-sidebar border-sidebar-border sticky bottom-0 mt-auto flex flex-col gap-1 border-t px-2 py-2"
      >
        <div className="flex min-w-0 items-center gap-1.5 text-xs group-data-[collapsible=icon]:hidden">
          <span
            aria-hidden
            className={cn(
              "size-2 shrink-0 rounded-full",
              session.state === "connected" ? "bg-emerald-500" : "animate-pulse bg-amber-500"
            )}
          />
          <span className="min-w-0 flex-1">
            <Link
              href={chatChannelPath(session.channel)}
              title={t("openStage")}
              className="text-foreground block truncate font-medium underline-offset-2 hover:underline"
            >
              {session.channel.name}
            </Link>
            <span className="text-muted-foreground block" role="status">
              {status}
            </span>
          </span>
        </div>
        {session.audioBlocked && (
          <button
            type="button"
            onClick={session.startAudio}
            className="text-primary flex items-center gap-1 text-xs underline-offset-2 hover:underline"
          >
            <Volume2 className="size-3.5" />
            {t("startAudio")}
          </button>
        )}
        <div className="flex items-center gap-1 group-data-[collapsible=icon]:flex-col">
          <BarButton
            label={t("mute")}
            pressed={session.micMuted}
            icon={session.micMuted ? MicOff : Mic}
            onClick={session.toggleMic}
          />
          <BarButton
            label={t("deafen")}
            pressed={session.deafened}
            icon={session.deafened ? HeadphoneOff : Headphones}
            onClick={session.toggleDeafen}
          />
          {session.canPublishCamera && (
            <BarButton
              label={session.cameraOn ? t("cameraOff") : t("cameraOn")}
              pressed={session.cameraOn}
              icon={session.cameraOn ? Video : VideoOff}
              onClick={session.toggleCamera}
              className={cn(session.cameraOn && "text-primary")}
            />
          )}
          {canShareScreen && (
            <BarButton
              label={session.screenSharing ? t("stopSharing") : t("shareScreen")}
              pressed={session.screenSharing}
              icon={session.screenSharing ? MonitorOff : MonitorUp}
              onClick={session.toggleScreenShare}
              className={cn(session.screenSharing && "text-primary")}
            />
          )}
          <BarButton
            label={t("leave")}
            icon={PhoneOff}
            onClick={session.leave}
            className="text-destructive hover:text-destructive ml-auto group-data-[collapsible=icon]:ml-0"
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
            "text-muted-foreground hover:text-foreground hover:bg-sidebar-accent focus-visible:ring-ring flex size-7 items-center justify-center focus-visible:ring-2 focus-visible:outline-none",
            pressed && "text-destructive",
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
