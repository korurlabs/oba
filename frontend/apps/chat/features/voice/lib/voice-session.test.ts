import { describe, expect, test } from "bun:test";
import { DisconnectReason, MediaDeviceFailure, RoomEvent, Track } from "livekit-client";
import { ChatChannelPurpose } from "@/features/chat/schemas";
import { ApiError } from "@oba/shared/api/axios";
import type { ChatVoiceTokenResponse } from "../schemas";
import {
  VoiceSession,
  voiceJoinNotice,
  type LiveKitModule,
  type VoiceNotice,
} from "./voice-session";

// LiveKit's room is a stand-in that records calls and fires events on demand;
// the enums are LiveKit's own.
class FakeAudioElement {
  muted = false;
  removed = false;
  remove() {
    this.removed = true;
  }
}

interface FakePublication {
  track: { sid: string };
  isMuted: boolean;
}

class FakeParticipant {
  publications = new Map<Track.Source, FakePublication>();
  isMicrophoneEnabled = false;
  constructor(
    readonly identity: string,
    readonly name: string
  ) {}

  getTrackPublication(source: Track.Source) {
    return this.publications.get(source);
  }
}

class FakeLocalParticipant extends FakeParticipant {
  permissions = {
    canPublish: true,
    canPublishSources: [Track.Source.Microphone, Track.Source.Camera, Track.Source.ScreenShare].map(
      Track.sourceToProto
    ),
  };
  videoError: unknown = null;
  stopped = false;
  constructor(private readonly room: FakeRoom) {
    super("me", "Me Myself");
  }

  get isCameraEnabled() {
    return this.publications.has(Track.Source.Camera);
  }

  get isScreenShareEnabled() {
    return this.publications.has(Track.Source.ScreenShare);
  }

  async setMicrophoneEnabled(enabled: boolean) {
    this.room.micCalls.push(enabled);
    if (this.room.micError) throw this.room.micError;
    this.isMicrophoneEnabled = enabled;
  }

  async setCameraEnabled(enabled: boolean) {
    this.setVideo(Track.Source.Camera, enabled);
  }

  async setScreenShareEnabled(enabled: boolean) {
    this.setVideo(Track.Source.ScreenShare, enabled);
  }

  private setVideo(source: Track.Source, enabled: boolean) {
    if (this.videoError) throw this.videoError;
    if (enabled) this.publications.set(source, { track: { sid: source }, isMuted: false });
    else this.publications.delete(source);
  }
}

class FakeRoom {
  static created: FakeRoom[] = [];
  handlers = new Map<string, ((...args: unknown[]) => void)[]>();
  canPlaybackAudio = true;
  connectError: unknown = null;
  micError: unknown = null;
  micCalls: boolean[] = [];
  connectedTo: [string, string] | null = null;
  disconnected = false;
  stoppedTracks: boolean | undefined;
  localParticipant = new FakeLocalParticipant(this);
  remoteParticipants = new Map<string, FakeParticipant>();

  constructor() {
    FakeRoom.created.push(this);
  }

  on(event: string, handler: (...args: unknown[]) => void) {
    this.handlers.set(event, [...(this.handlers.get(event) ?? []), handler]);
    return this;
  }

  emit(event: string, ...args: unknown[]) {
    for (const handler of this.handlers.get(event) ?? []) handler(...args);
  }

  async connect(url: string, token: string) {
    if (this.connectError) throw this.connectError;
    this.connectedTo = [url, token];
  }

  async disconnect(stopTracks?: boolean) {
    this.disconnected = true;
    this.stoppedTracks = stopTracks;
  }

  async startAudio() {
    this.canPlaybackAudio = true;
  }
}

const liveKit = {
  Room: FakeRoom,
  RoomEvent,
  Track,
  DisconnectReason,
  MediaDeviceFailure,
} as unknown as LiveKitModule;

function grant(channelId: string): ChatVoiceTokenResponse {
  return {
    serverUrl: "wss://livekit.test",
    roomName: `kazan-voice-${channelId}`,
    token: `token-${channelId}`,
    expiresAt: "2026-12-19T10:15:00Z",
  };
}

function setup(
  options: {
    issueToken?: (channelId: string) => Promise<ChatVoiceTokenResponse>;
    prepare?: (room: FakeRoom) => void;
  } = {}
) {
  FakeRoom.created = [];
  const notices: VoiceNotice[] = [];
  const appended: FakeAudioElement[] = [];
  const session = new VoiceSession({
    loadLiveKit: async () => {
      const Room = class extends FakeRoom {
        constructor() {
          super();
          options.prepare?.(this);
        }
      };
      return { ...liveKit, Room } as unknown as LiveKitModule;
    },
    issueToken: options.issueToken ?? (async (channelId) => grant(channelId)),
    audioContainer: () =>
      ({
        appendChild: (element: FakeAudioElement) => appended.push(element),
      }) as unknown as HTMLElement,
  });
  session.setNotifier((notice) => notices.push(notice));
  return { session, notices, appended };
}

const lounge = { id: "lounge", name: "Lounge", slug: "lounge", purpose: ChatChannelPurpose.GENERAL };
const standup = { id: "standup", name: "Standup", slug: "standup", purpose: ChatChannelPurpose.GENERAL };

function audioTrack(element: FakeAudioElement) {
  return { kind: Track.Kind.Audio, attach: () => element, detach: () => [element] };
}

describe("VoiceSession", () => {
  test("join connects with the issued token and turns the microphone on", async () => {
    const { session, notices } = setup();

    await session.join(lounge);

    const room = FakeRoom.created[0]!;
    expect(room.connectedTo).toEqual(["wss://livekit.test", "token-lounge"]);
    expect(room.micCalls).toEqual([true]);
    expect(session.getSnapshot()).toMatchObject({
      channel: lounge,
      state: "connected",
      micMuted: false,
    });
    expect(notices).toEqual([]);
  });

  test("joining another channel leaves the first call", async () => {
    const { session } = setup();
    await session.join(lounge);

    await session.join(standup);

    expect(FakeRoom.created[0]!.disconnected).toBe(true);
    expect(FakeRoom.created[1]!.connectedTo?.[1]).toBe("token-standup");
    expect(session.getSnapshot().channel).toEqual(standup);
  });

  test("a join overtaken by a leave never connects", async () => {
    let release: () => void = () => undefined;
    const { session } = setup({
      issueToken: (channelId) =>
        new Promise((resolve) => {
          release = () => resolve(grant(channelId));
        }),
    });

    const joining = session.join(lounge);
    await session.leave();
    release();
    await joining;

    expect(FakeRoom.created).toHaveLength(0);
    expect(session.getSnapshot().state).toBe("idle");
  });

  test("a refused token goes back to idle and says voice is unavailable", async () => {
    const { session, notices } = setup({
      issueToken: async () => {
        throw new ApiError("unavailable", { status: 503, code: "KAZ_UPS_003" });
      },
    });

    await session.join(lounge);

    expect(session.getSnapshot().state).toBe("idle");
    expect(notices).toEqual(["unavailable"]);
  });

  test("a failed connection goes back to idle and says the join failed", async () => {
    const { session, notices } = setup({
      prepare: (room) => {
        room.connectError = new Error("could not establish signal connection");
      },
    });

    await session.join(lounge);

    expect(session.getSnapshot()).toMatchObject({ channel: null, state: "idle" });
    expect(notices).toEqual(["joinFailed"]);
  });

  test("a denied microphone stays in the call, muted, and says why", async () => {
    const denied = new DOMException("Permission denied", "NotAllowedError");
    const { session, notices } = setup({
      prepare: (room) => {
        room.micError = denied;
      },
    });

    await session.join(lounge);

    expect(session.getSnapshot()).toMatchObject({ state: "connected", micMuted: true });
    expect(notices).toEqual(["micDenied"]);
  });

  test("deafen silences the others and the microphone; undeafen restores the microphone", async () => {
    const { session, appended } = setup();
    await session.join(lounge);
    const room = FakeRoom.created[0]!;
    const voice = new FakeAudioElement();
    room.emit(RoomEvent.TrackSubscribed, audioTrack(voice));

    await session.toggleDeafen();
    expect(appended).toEqual([voice]);
    expect(voice.muted).toBe(true);
    expect(session.getSnapshot()).toMatchObject({ deafened: true, micMuted: true });

    await session.toggleDeafen();
    expect(voice.muted).toBe(false);
    expect(session.getSnapshot()).toMatchObject({ deafened: false, micMuted: false });
    expect(room.micCalls).toEqual([true, false, true]);
  });

  test("undeafen keeps a microphone muted that was muted before", async () => {
    const { session } = setup();
    await session.join(lounge);
    await session.toggleMic();

    await session.toggleDeafen();
    await session.toggleDeafen();

    expect(session.getSnapshot()).toMatchObject({ deafened: false, micMuted: true });
  });

  test("a join that completes while deafened keeps the microphone off, also after undeafen", async () => {
    const connecting = Promise.withResolvers<void>();
    const connected = Promise.withResolvers<void>();
    const { session } = setup({
      prepare: (room) => {
        room.connect = async () => {
          connecting.resolve();
          await connected.promise;
        };
      },
    });
    const joined = session.join(lounge);
    await connecting.promise;

    await session.toggleDeafen();
    connected.resolve();
    await joined;
    const room = FakeRoom.created[0]!;
    expect(session.getSnapshot()).toMatchObject({ state: "connected", deafened: true, micMuted: true });
    expect(room.micCalls).toEqual([]);

    await session.toggleDeafen();
    expect(session.getSnapshot()).toMatchObject({ deafened: false, micMuted: true });
    expect(room.micCalls).toEqual([]);
  });

  test("active speakers are the identities LiveKit reports", async () => {
    const { session } = setup();
    await session.join(lounge);

    FakeRoom.created[0]!.emit(RoomEvent.ActiveSpeakersChanged, [{ identity: "ada" }]);

    expect([...session.getSnapshot().activeSpeakerIds]).toEqual(["ada"]);
  });

  test("the muted are the people without a microphone on, followed as they mute and unmute", async () => {
    const ada = new FakeParticipant("ada", "Ada Lovelace");
    const grace = new FakeParticipant("grace", "Grace Hopper");
    ada.isMicrophoneEnabled = true;
    const { session } = setup({
      prepare: (room) => {
        room.remoteParticipants.set("ada", ada).set("grace", grace);
      },
    });
    const muted = () => [...session.getSnapshot().mutedIds];
    await session.join(lounge);
    const room = FakeRoom.created[0]!;
    room.emit(RoomEvent.LocalTrackPublished);
    expect(muted()).toEqual(["grace"]);

    grace.isMicrophoneEnabled = true;
    room.emit(RoomEvent.TrackUnmuted);
    expect(muted()).toEqual([]);

    ada.isMicrophoneEnabled = false;
    room.emit(RoomEvent.TrackMuted);
    expect(muted()).toEqual(["ada"]);

    await session.toggleMic();
    room.emit(RoomEvent.TrackMuted);
    expect(muted()).toEqual(["me", "ada"]);
  });

  test("a join in another tab drops this one and says it is connected elsewhere", async () => {
    const { session, notices } = setup();
    await session.join(lounge);
    const voice = new FakeAudioElement();
    FakeRoom.created[0]!.emit(RoomEvent.TrackSubscribed, audioTrack(voice));

    FakeRoom.created[0]!.emit(RoomEvent.Disconnected, DisconnectReason.DUPLICATE_IDENTITY);

    expect(session.getSnapshot().state).toBe("idle");
    expect(voice.removed).toBe(true);
    expect(notices).toEqual(["connectedElsewhere"]);
  });

  test("leaving says nothing", async () => {
    const { session, notices } = setup();
    await session.join(lounge);

    await session.leave();
    FakeRoom.created[0]!.emit(RoomEvent.Disconnected, DisconnectReason.CLIENT_INITIATED);

    expect(FakeRoom.created[0]!.disconnected).toBe(true);
    expect(FakeRoom.created[0]!.stoppedTracks).toBe(true);
    expect(notices).toEqual([]);
  });

  test("the stage lists the user first, then the others with their video", async () => {
    const { session } = setup();
    await session.join(lounge);
    const room = FakeRoom.created[0]!;
    const ada = new FakeParticipant("ada", "Ada Lovelace");
    ada.publications.set(Track.Source.ScreenShare, { track: { sid: "screen" }, isMuted: false });
    ada.publications.set(Track.Source.Camera, { track: { sid: "camera" }, isMuted: true });
    room.remoteParticipants.set("ada", ada);

    room.emit(RoomEvent.ParticipantConnected, ada);

    expect(session.getSnapshot().participants).toEqual([
      { identity: "me", name: "Me Myself", local: true, camera: null, screen: null },
      { identity: "ada", name: "Ada Lovelace", local: false, camera: null, screen: { sid: "screen" } },
    ] as never);
  });

  test("camera and screen share publish and stop their tracks", async () => {
    const { session, notices } = setup();
    await session.join(lounge);
    expect(session.getSnapshot()).toMatchObject({ canPublishCamera: true, canPublishScreen: true });

    await session.toggleCamera();
    await session.toggleScreenShare();
    expect(session.getSnapshot()).toMatchObject({ cameraOn: true, screenSharing: true });
    expect(session.getSnapshot().participants[0]?.camera).toEqual({ sid: Track.Source.Camera } as never);

    await session.toggleCamera();
    await session.toggleScreenShare();
    expect(session.getSnapshot()).toMatchObject({ cameraOn: false, screenSharing: false });
    expect(notices).toEqual([]);
  });

  test("the browser's own stop of a screen share clears it", async () => {
    const { session } = setup();
    await session.join(lounge);
    await session.toggleScreenShare();
    const room = FakeRoom.created[0]!;

    room.localParticipant.publications.delete(Track.Source.ScreenShare);
    room.emit(RoomEvent.LocalTrackUnpublished);

    expect(session.getSnapshot().screenSharing).toBe(false);
  });

  test("a denied camera or screen picker stays in the call and says why", async () => {
    const { session, notices } = setup({
      prepare: (room) => {
        room.localParticipant.videoError = new DOMException("Permission denied", "NotAllowedError");
      },
    });
    await session.join(lounge);

    await session.toggleCamera();
    await session.toggleScreenShare();

    expect(session.getSnapshot()).toMatchObject({ state: "connected", cameraOn: false, screenSharing: false });
    expect(notices).toEqual(["cameraDenied", "screenDenied"]);
  });

  test("a failed camera says it could not start", async () => {
    const { session, notices } = setup({
      prepare: (room) => {
        room.localParticipant.videoError = new DOMException("Could not start video source", "NotReadableError");
      },
    });
    await session.join(lounge);

    await session.toggleCamera();

    expect(notices).toEqual(["cameraFailed"]);
  });

  test("only the sources the token grants are published", async () => {
    const { session } = setup({
      prepare: (room) => {
        room.localParticipant.permissions.canPublishSources = [Track.sourceToProto(Track.Source.Microphone)];
      },
    });
    await session.join(lounge);

    await session.toggleCamera();
    await session.toggleScreenShare();

    expect(session.getSnapshot()).toMatchObject({
      canPublishCamera: false,
      canPublishScreen: false,
      cameraOn: false,
      screenSharing: false,
    });
  });

  test("blocked playback is shown until the user starts the sound", async () => {
    const { session } = setup({
      prepare: (room) => {
        room.canPlaybackAudio = false;
      },
    });
    await session.join(lounge);
    expect(session.getSnapshot().audioBlocked).toBe(true);

    await session.startAudio();

    expect(session.getSnapshot().audioBlocked).toBe(false);
  });
});

describe("voiceJoinNotice", () => {
  test("names the token endpoint's refusals and treats anything else as a failure", () => {
    expect(voiceJoinNotice(new ApiError("x", { status: 404, code: "KAZ_NOT_015" }))).toBe(
      "notFound"
    );
    expect(voiceJoinNotice(new ApiError("x", { status: 422, code: "KAZ_VAL_114" }))).toBe(
      "notVoice"
    );
    expect(voiceJoinNotice(new ApiError("x", { status: 503, code: "KAZ_UPS_003" }))).toBe(
      "unavailable"
    );
    expect(voiceJoinNotice(new Error("network"))).toBe("joinFailed");
  });
});
