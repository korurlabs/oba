import { afterEach, beforeEach, describe, expect, test } from "bun:test";
import type { Client, StompConfig } from "@stomp/stompjs";

import { createRealtimeConnection, type RealtimeConnection, type RealtimeStatus } from "./stomp-client";

/**
 * The parts of a stompjs `Client` the connection drives. Nothing is opened: a
 * test plays the transport by calling the callbacks the connection configured.
 */
class FakeClient {
  config: StompConfig = {};
  brokerURL: string = "";
  connected: boolean = false;
  activations: number = 0;

  configure(config: StompConfig): void {
    this.config = { ...this.config, ...config };
  }

  activate(): void {
    this.activations += 1;
  }

  deactivate(): Promise<void> {
    this.connected = false;
    return Promise.resolve();
  }

  subscribe(): { id: string; unsubscribe: () => void } {
    return { id: "sub", unsubscribe: () => undefined };
  }

  /** Runs the ticket step stompjs runs before it opens the socket. */
  async runBeforeConnect(): Promise<void> {
    await this.config.beforeConnect?.(this as unknown as Client);
  }

  /** The server accepted CONNECT. */
  acceptConnect(): void {
    this.connected = true;
    this.config.onConnect?.({ command: "CONNECTED", headers: {}, body: "" } as never);
  }

  /** The socket closed. */
  close(): void {
    this.connected = false;
    this.config.onWebSocketClose?.({} as never);
  }
}

const originalNavigator: PropertyDescriptor | undefined = Object.getOwnPropertyDescriptor(globalThis, "navigator");

/** What `navigator.onLine` says; Chrome on macOS says false behind some VPNs while the network works. */
function setBrowserOnline(onLine: boolean): void {
  Object.defineProperty(globalThis, "navigator", { value: { onLine }, configurable: true, writable: true });
}

let clients: FakeClient[];
let statuses: RealtimeStatus[];
let ticketRequests: number;
let connection: RealtimeConnection | null;

function connect(): RealtimeConnection {
  connection = createRealtimeConnection({
    brokerUrl: "wss://api.example.test/ws",
    organizationId: "org-1",
    getTicket: async () => {
      ticketRequests += 1;
      return { ticket: `ticket-${ticketRequests}` };
    },
    onStatus: (status: RealtimeStatus) => {
      statuses.push(status);
    },
    onConnected: () => undefined,
    onFrame: () => undefined,
    onMalformedFrame: () => undefined,
    createClient: () => {
      const client: FakeClient = new FakeClient();
      clients.push(client);
      return client as unknown as Client;
    },
    random: () => 0,
  });
  return connection;
}

beforeEach(() => {
  clients = [];
  statuses = [];
  ticketRequests = 0;
  connection = null;
});

afterEach(() => {
  connection?.stop();
  if (originalNavigator) {
    Object.defineProperty(globalThis, "navigator", originalNavigator);
  } else {
    delete (globalThis as { navigator?: unknown }).navigator;
  }
});

describe("createRealtimeConnection while the browser reports offline", () => {
  test("still opens an attempt and asks for a ticket", async () => {
    setBrowserOnline(false);
    connect().start();

    expect(statuses).toEqual(["connecting"]);
    expect(clients).toHaveLength(1);
    expect(clients[0]?.activations).toBe(1);

    await clients[0]?.runBeforeConnect();
    expect(ticketRequests).toBe(1);
    expect(clients[0]?.brokerURL).toBe("wss://api.example.test/ws?ticket=ticket-1");
  });

  test("reaches connected when the network in fact works", async () => {
    setBrowserOnline(false);
    connect().start();
    await clients[0]?.runBeforeConnect();
    clients[0]?.acceptConnect();

    expect(statuses).toEqual(["connecting", "connected"]);
  });

  test("backs off after a failed attempt instead of waiting for an online event", async () => {
    setBrowserOnline(false);
    const realtime: RealtimeConnection = connect();
    realtime.start();
    await clients[0]?.runBeforeConnect();
    clients[0]?.close();

    expect(statuses).toEqual(["connecting", "reconnecting"]);

    // Retry skips the backoff wait and opens the next attempt.
    realtime.retry();
    expect(clients).toHaveLength(2);
    expect(clients[1]?.activations).toBe(1);
  });

  test("behaves the same when the browser reports online", async () => {
    setBrowserOnline(true);
    connect().start();
    await clients[0]?.runBeforeConnect();
    clients[0]?.acceptConnect();

    expect(statuses).toEqual(["connecting", "connected"]);
  });
});
