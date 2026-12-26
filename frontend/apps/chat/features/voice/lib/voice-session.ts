import type * as LiveKit from "livekit-client";
import { isApiError } from "@oba/shared/api/axios";
import { CHAT_ERROR_CODES, type ChatChannelResponse } from "@/features/chat/schemas";
import type { ChatVoiceTokenResponse } from "../schemas";

/** The parts of the LiveKit browser SDK a call uses; loaded on the first join, so pages without a call never download it. */
export type LiveKitModule = Pick<
  typeof LiveKit,
  "Room" | "RoomEvent" | "Track" | "DisconnectReason" | "MediaDeviceFailure"
>;

export type VoiceChannelRef = Pick<ChatChannelResponse, "id" | "name" | "slug" | "purpose">;

export type VoiceConnectionState = "idle" | "connecting" | "connected" | "reconnecting";

export interface VoiceSessionSnapshot {
  /** The channel of the call; null while idle. */
  channel: VoiceChannelRef | null;
  state: VoiceConnectionState;
  micMuted: boolean;
  deafened: boolean;
  /** The browser refused to play sound before a click; the bar offers to start it. */
  audioBlocked: boolean;
  /** LiveKit identities, which are user ids, of who is speaking now, the user included. */
  activeSpeakerIds: ReadonlySet<string>;
  /** Identities of who in the call has no microphone on, the user included. */
  mutedIds: ReadonlySet<string>;
  cameraOn: boolean;
  screenSharing: boolean;
  /** What the call's token lets the user publish besides the microphone. */
  canPublishCamera: boolean;
  canPublishScreen: boolean;
  /** Everyone in the call, the user first, with the video each shows. */
  participants: readonly VoiceStageParticipant[];
}

export interface VoiceStageParticipant {
  /** The user id. */
  identity: string;
  name: string;
  local: boolean;
  camera: LiveKit.Track | null;
  screen: LiveKit.Track | null;
}

/** What the user is told about a call, by key under `voice.notices`. */
export type VoiceNotice =
  | "unavailable"
  | "notFound"
  | "notVoice"
  | "joinFailed"
  | "micDenied"
  | "micFailed"
  | "cameraDenied"
  | "cameraFailed"
  | "screenDenied"
  | "screenFailed"
  | "connectedElsewhere"
  | "disconnected"
  | "actionFailed";

export interface VoiceSessionDeps {
  loadLiveKit: () => Promise<LiveKitModule>;
  issueToken: (channelId: string) => Promise<ChatVoiceTokenResponse>;
  /** Where the hidden elements that play the others' voices go. */
  audioContainer: () => HTMLElement;
}

export const IDLE_VOICE_SESSION: VoiceSessionSnapshot = {
  channel: null,
  state: "idle",
  micMuted: true,
  deafened: false,
  audioBlocked: false,
  activeSpeakerIds: new Set(),
  mutedIds: new Set(),
  cameraOn: false,
  screenSharing: false,
  canPublishCamera: false,
  canPublishScreen: false,
  participants: [],
};

/** The notice of a refused or failed join: the token endpoint's refusals by code, anything else as a failure. */
export function voiceJoinNotice(error: unknown): VoiceNotice {
  if (isApiError(error, CHAT_ERROR_CODES.voiceUnavailable)) return "unavailable";
  if (isApiError(error, CHAT_ERROR_CODES.channelNotFound)) return "notFound";
  if (isApiError(error, CHAT_ERROR_CODES.voiceChannelNotVoice)) return "notVoice";
  return "joinFailed";
}

/**
 * The tab's one voice call. It holds at most one LiveKit room, so joining a
 * channel leaves the one before, and a join that a later join or a leave
 * overtook is dropped when it completes. React reads it through
 * `useSyncExternalStore`; the provider owns it so the call outlives the page.
 */
export class VoiceSession {
  private snapshot: VoiceSessionSnapshot = IDLE_VOICE_SESSION;
  private readonly listeners = new Set<() => void>();
  private room: LiveKit.Room | null = null;
  private liveKit: LiveKitModule | null = null;
  /** Counts joins and leaves; a join whose number is no longer current was overtaken. */
  private attempt = 0;
  private micMutedBeforeDeafen = true;
  private readonly audioElements = new Set<HTMLMediaElement>();
  private notify: (notice: VoiceNotice) => void = (notice) => {
    console.error("[voice] notice before the session is shown", notice);
  };

  constructor(private readonly deps: VoiceSessionDeps) {}

  subscribe = (listener: () => void): (() => void) => {
    this.listeners.add(listener);
    return () => this.listeners.delete(listener);
  };

  getSnapshot = (): VoiceSessionSnapshot => this.snapshot;

  /** Tells the user about a call, in the current language. */
  setNotifier(notify: (notice: VoiceNotice) => void): void {
    this.notify = notify;
  }

  /** Runs a control's action; a failure the action does not report itself is told as a failed action. */
  perform(action: () => Promise<void>): void {
    action().catch((error: unknown) => {
      console.error("[voice] call action failed", error);
      this.notify("actionFailed");
    });
  }

  async join(channel: VoiceChannelRef): Promise<void> {
    if (this.snapshot.channel?.id === channel.id) return;
    // The attempt is taken before anything is awaited, so a leave right after the click wins.
    const previous = this.room;
    const attempt = ++this.attempt;
    this.reset();
    this.update({ channel, state: "connecting" });

    let room: LiveKit.Room;
    let liveKit: LiveKitModule;
    try {
      if (previous) await previous.disconnect(true);
      const [loaded, grant] = await Promise.all([
        this.deps.loadLiveKit(),
        this.deps.issueToken(channel.id),
      ]);
      if (attempt !== this.attempt) return;
      room = new loaded.Room({ adaptiveStream: true, dynacast: true });
      liveKit = loaded;
      this.liveKit = loaded;
      this.room = room;
      this.listen(room, loaded);
      await room.connect(grant.serverUrl, grant.token);
    } catch (error) {
      if (attempt !== this.attempt) {
        // No-op by design -- reason: the user already left or joined another channel, whose state the bar shows.
        console.warn("[voice] an overtaken join failed", error);
        return;
      }
      console.error("[voice] join failed", error);
      this.reset();
      this.notify(voiceJoinNotice(error));
      return;
    }
    if (attempt !== this.attempt) return;

    this.update({ state: "connected", audioBlocked: !room.canPlaybackAudio });
    this.refresh(room, liveKit);
    // Deafened while connecting: the microphone stays off, as it was when the user deafened.
    if (!this.snapshot.deafened) await this.setMicrophone(true);
  }

  async leave(): Promise<void> {
    this.attempt++;
    const room = this.room;
    this.reset();
    // Stops the microphone, camera and screen tracks too, so the browser lets go of them.
    if (room) await room.disconnect(true);
  }

  async toggleMic(): Promise<void> {
    if (!this.room) return;
    const unmute = this.snapshot.micMuted;
    // Speaking while deafened would talk into a call one cannot hear.
    if (unmute && this.snapshot.deafened) this.setDeafened(false);
    await this.setMicrophone(unmute);
  }

  /** Silences the others and the microphone; undeafening gives the microphone back its state from before. */
  async toggleDeafen(): Promise<void> {
    if (!this.room) return;
    if (this.snapshot.deafened) {
      this.setDeafened(false);
      if (!this.micMutedBeforeDeafen) await this.setMicrophone(true);
      return;
    }
    this.micMutedBeforeDeafen = this.snapshot.micMuted;
    this.setDeafened(true);
    if (!this.snapshot.micMuted) await this.setMicrophone(false);
  }

  async toggleCamera(): Promise<void> {
    await this.setVideo("camera", !this.snapshot.cameraOn);
  }

  /** Must run in a click: the browser asks which screen or window to share. */
  async toggleScreenShare(): Promise<void> {
    await this.setVideo("screen", !this.snapshot.screenSharing);
  }

  /** Starts the sound the browser held back; must run in a click. */
  async startAudio(): Promise<void> {
    const room = this.room;
    if (!room) return;
    await room.startAudio();
    this.update({ audioBlocked: !room.canPlaybackAudio });
  }

  private listen(room: LiveKit.Room, liveKit: LiveKitModule): void {
    const { RoomEvent } = liveKit;
    const refresh = () => {
      if (this.room === room) this.refresh(room, liveKit);
    };
    for (const event of [
      RoomEvent.ParticipantConnected,
      RoomEvent.ParticipantDisconnected,
      RoomEvent.ParticipantNameChanged,
      RoomEvent.ParticipantPermissionsChanged,
      RoomEvent.TrackSubscribed,
      RoomEvent.TrackUnsubscribed,
      RoomEvent.TrackMuted,
      RoomEvent.TrackUnmuted,
      // Also fired when the browser's own "Stop sharing" ends a screen share.
      RoomEvent.LocalTrackPublished,
      RoomEvent.LocalTrackUnpublished,
    ]) {
      room.on(event, refresh);
    }
    room
      .on(RoomEvent.ActiveSpeakersChanged, (speakers) => {
        this.update({ activeSpeakerIds: new Set(speakers.map((speaker) => speaker.identity)) });
      })
      .on(RoomEvent.Reconnecting, () => this.update({ state: "reconnecting" }))
      .on(RoomEvent.Reconnected, () => this.update({ state: "connected" }))
      .on(RoomEvent.AudioPlaybackStatusChanged, () => {
        this.update({ audioBlocked: !room.canPlaybackAudio });
      })
      .on(RoomEvent.TrackSubscribed, (track) => {
        if (track.kind !== liveKit.Track.Kind.Audio) return;
        const element = track.attach();
        element.muted = this.snapshot.deafened;
        this.audioElements.add(element);
        this.deps.audioContainer().appendChild(element);
      })
      .on(RoomEvent.TrackUnsubscribed, (track) => {
        for (const element of track.detach()) this.removeAudioElement(element);
      })
      .on(RoomEvent.Disconnected, (reason) => {
        // A leave clears the room first, so only a disconnect the user did not ask for gets here.
        if (this.room !== room) return;
        console.warn("[voice] disconnected by the server or the network", reason);
        this.attempt++;
        this.reset();
        this.notify(
          reason === liveKit.DisconnectReason.DUPLICATE_IDENTITY
            ? "connectedElsewhere"
            : "disconnected"
        );
      });
  }

  /**
   * Turns the microphone on or off. A refused or missing microphone leaves
   * the user in the call, muted, and says why.
   */
  private async setMicrophone(enabled: boolean): Promise<void> {
    const room = this.room;
    const liveKit = this.liveKit;
    if (!room || !liveKit) return;
    try {
      await room.localParticipant.setMicrophoneEnabled(enabled);
      if (this.room === room) this.update({ micMuted: !enabled });
    } catch (error) {
      console.warn("[voice] microphone could not be switched", error);
      if (this.room !== room) return;
      this.update({ micMuted: true });
      const denied =
        liveKit.MediaDeviceFailure.getFailure(error) ===
        liveKit.MediaDeviceFailure.PermissionDenied;
      this.notify(denied ? "micDenied" : "micFailed");
    }
  }

  /**
   * Publishes or stops the camera or a shared screen, and only what the
   * call's token grants. A refused device or screen picker leaves the call
   * as it was and says why.
   */
  private async setVideo(kind: "camera" | "screen", enabled: boolean): Promise<void> {
    const room = this.room;
    const liveKit = this.liveKit;
    if (!room || !liveKit) return;
    const granted = kind === "camera" ? this.snapshot.canPublishCamera : this.snapshot.canPublishScreen;
    if (enabled && !granted) return;
    try {
      if (kind === "camera") await room.localParticipant.setCameraEnabled(enabled);
      // Screen audio is granted as its own source, so a shared tab may carry its sound.
      else await room.localParticipant.setScreenShareEnabled(enabled, { audio: true });
    } catch (error) {
      console.warn(`[voice] ${kind} could not be switched`, error);
      if (this.room !== room) return;
      const denied =
        liveKit.MediaDeviceFailure.getFailure(error) ===
        liveKit.MediaDeviceFailure.PermissionDenied;
      if (kind === "camera") this.notify(denied ? "cameraDenied" : "cameraFailed");
      else this.notify(denied ? "screenDenied" : "screenFailed");
    }
    if (this.room === room) this.refresh(room, liveKit);
  }

  /** Reads the call's people, their video and the user's grants from the room. */
  private refresh(room: LiveKit.Room, liveKit: LiveKitModule): void {
    const { Source } = liveKit.Track;
    const local = room.localParticipant;
    const video = (participant: LiveKit.Participant, source: LiveKit.Track.Source) => {
      const publication = participant.getTrackPublication(source);
      return publication?.track && !publication.isMuted ? publication.track : null;
    };
    const permissions = local.permissions;
    // A token that lists no sources lets the user publish every source.
    const grants = (source: LiveKit.Track.Source) =>
      !!permissions?.canPublish &&
      (permissions.canPublishSources.length === 0 ||
        permissions.canPublishSources.includes(liveKit.Track.sourceToProto(source)));
    const people = [local, ...room.remoteParticipants.values()];
    this.update({
      mutedIds: new Set(
        people.filter((participant) => !participant.isMicrophoneEnabled).map((participant) => participant.identity)
      ),
      cameraOn: local.isCameraEnabled,
      screenSharing: local.isScreenShareEnabled,
      canPublishCamera: grants(Source.Camera),
      canPublishScreen: grants(Source.ScreenShare),
      participants: people.map((participant) => ({
        identity: participant.identity,
        name: participant.name || participant.identity,
        local: participant === local,
        camera: video(participant, Source.Camera),
        screen: video(participant, Source.ScreenShare),
      })),
    });
  }

  private setDeafened(deafened: boolean): void {
    for (const element of this.audioElements) element.muted = deafened;
    this.update({ deafened });
  }

  private removeAudioElement(element: HTMLMediaElement): void {
    element.remove();
    this.audioElements.delete(element);
  }

  private reset(): void {
    for (const element of [...this.audioElements]) this.removeAudioElement(element);
    this.room = null;
    this.update(IDLE_VOICE_SESSION);
  }

  private update(patch: Partial<VoiceSessionSnapshot>): void {
    this.snapshot = { ...this.snapshot, ...patch };
    for (const listener of this.listeners) listener();
  }
}
