import { sse } from "~/services/api";

/**
 * Shared client for the multiplexed "/api/events" stream.
 *
 * One connection serves every subscriber. It opens when the first listener subscribes,
 * reconnects one second after an unexpected drop while listeners remain, and closes when
 * the last listener unsubscribes.
 *
 * @see app/src/main/java/com/clma/app/web/routes/EventsRoutes.kt
 */

export const EVENT_SETTINGS = "settings";
export const EVENT_CONVERSATION_LIST_INVALIDATE = "conversation_list_invalidate";
export const EVENT_FOLDERS = "folders";

type Listener = (data: unknown) => void;

const RECONNECT_DELAY_MS = 1000;

const listenersByEvent = new Map<string, Set<Listener>>();
let connection: AbortController | null = null;
let connected = false;
let reconnectHandle: ReturnType<typeof setTimeout> | null = null;

const anyListeners = () => [...listenersByEvent.values()].some((set) => set.size > 0);

function deliver(event: string, data: unknown) {
  for (const listener of listenersByEvent.get(event) ?? []) {
    try {
      listener(data);
    } catch (error) {
      console.error('Events listener for "' + event + '" failed:', error);
    }
  }
}

function openConnection() {
  if (connected || !anyListeners()) return;
  connected = true;

  const controller = new AbortController();
  connection = controller;

  void sse<unknown>(
    "events",
    {
      onMessage: ({ event, data }) => deliver(event, data),
      onError: (error) => console.error("Events SSE error:", error),
      onClose: () => {
        connected = false;
        if (connection === controller) connection = null;
        const dropped = !controller.signal.aborted;
        if (dropped && anyListeners() && reconnectHandle === null) {
          reconnectHandle = setTimeout(() => {
            reconnectHandle = null;
            openConnection();
          }, RECONNECT_DELAY_MS);
        }
      },
    },
    { signal: controller.signal },
  );
}

function closeIfUnused() {
  if (anyListeners()) return;
  if (reconnectHandle !== null) {
    clearTimeout(reconnectHandle);
    reconnectHandle = null;
  }
  connection?.abort();
  connection = null;
  connected = false;
}

/** Subscribe to one event name on the shared stream. Returns a function that unsubscribes. */
export function subscribeToEvent<T>(eventType: string, listener: (data: T) => void): () => void {
  const set = listenersByEvent.get(eventType) ?? new Set<Listener>();
  listenersByEvent.set(eventType, set);
  const entry = listener as Listener;
  set.add(entry);
  openConnection();

  let active = true;
  return () => {
    if (!active) return;
    active = false;
    set.delete(entry);
    closeIfUnused();
  };
}
