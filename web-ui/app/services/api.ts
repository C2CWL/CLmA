import ky, { HTTPError, type Options } from "ky";

// Browser storage key and window event name shared with the auth gate; must stay unchanged.
const AUTH_STORAGE_KEY = "rikkahub:web-auth";
const AUTH_REQUIRED_EVENT = "rikkahub:web-auth-required";
// Treat a token as expired slightly early so it does not die mid-request.
const EXPIRY_MARGIN_MS = 10_000;
const REQUEST_TIMEOUT_MS = 30_000;

interface ErrorResponse {
  error: string;
  code: number;
}

interface WebAuthTokenResponse {
  token: string;
  expiresAt: number;
}

interface WebAuthRequiredEventDetail {
  message: string;
  code: number;
}

export class ApiError extends Error {
  code: number;

  constructor(message: string, code: number) {
    super(message);
    this.name = "ApiError";
    this.code = code;
  }
}

const inBrowser = () => typeof window !== "undefined";

function loadStoredAuth(): WebAuthTokenResponse | null {
  if (!inBrowser()) return null;
  const raw = window.localStorage.getItem(AUTH_STORAGE_KEY);
  if (!raw) return null;
  try {
    const value = JSON.parse(raw) as unknown;
    if (typeof value !== "object" || value === null) return null;
    const { token, expiresAt } = value as Partial<WebAuthTokenResponse>;
    if (typeof token !== "string" || typeof expiresAt !== "number") return null;
    return { token, expiresAt };
  } catch {
    return null;
  }
}

export function setWebAuthToken(token: string, expiresAt: number): void {
  if (!inBrowser()) return;
  window.localStorage.setItem(AUTH_STORAGE_KEY, JSON.stringify({ token, expiresAt }));
}

export function clearWebAuthToken(): void {
  if (!inBrowser()) return;
  window.localStorage.removeItem(AUTH_STORAGE_KEY);
}

function currentToken(): string | null {
  const auth = loadStoredAuth();
  if (!auth) return null;
  const expired = Date.now() >= auth.expiresAt - EXPIRY_MARGIN_MS;
  if (!expired) return auth.token;
  clearWebAuthToken();
  return null;
}

function notifyAuthRequired(detail: WebAuthRequiredEventDetail) {
  if (!inBrowser()) return;
  window.dispatchEvent(new CustomEvent<WebAuthRequiredEventDetail>(AUTH_REQUIRED_EVENT, { detail }));
}

export function onWebAuthRequired(listener: (detail: WebAuthRequiredEventDetail) => void): () => void {
  if (!inBrowser()) return () => {};
  const handler = (event: Event) => listener((event as CustomEvent<WebAuthRequiredEventDetail>).detail);
  window.addEventListener(AUTH_REQUIRED_EVENT, handler);
  return () => window.removeEventListener(AUTH_REQUIRED_EVENT, handler);
}

const http = ky.create({
  prefixUrl: "/api",
  timeout: REQUEST_TIMEOUT_MS,
  hooks: {
    beforeRequest: [
      (request) => {
        if (request.headers.has("Authorization")) return;
        const token = currentToken();
        if (token) request.headers.set("Authorization", "Bearer " + token);
      },
    ],
  },
});

/** Turns ky errors into ApiError, and on 401 (except a failed login) asks the UI to show the login gate. */
async function toApiError(error: unknown): Promise<never> {
  if (!(error instanceof HTTPError)) throw error;

  const { response } = error;
  let body: ErrorResponse | undefined;
  try {
    body = (await response.json()) as ErrorResponse;
  } catch {
    body = undefined;
  }
  const code = body?.code ?? response.status;
  const message = body?.error ?? error.message;

  if (code === 401 && !response.url.includes("/api/auth/token")) {
    clearWebAuthToken();
    notifyAuthRequired({ message, code });
  }
  throw new ApiError(message, code);
}

async function attempt<T>(run: () => Promise<T>): Promise<T> {
  try {
    return await run();
  } catch (error) {
    return toApiError(error);
  }
}

const api = {
  getFile: (path: string, signal?: AbortSignal): Promise<Blob> =>
    attempt(() => http.get(path, { signal }).blob()),

  get: <T>(url: string, options?: Options): Promise<T> =>
    attempt(() => http.get(url, options).json<T>()),

  post: <T>(url: string, data?: unknown, options?: Options): Promise<T> =>
    attempt(() => http.post(url, { ...options, json: data }).json<T>()),

  postMultipart: <T>(url: string, formData: FormData, options?: Options): Promise<T> =>
    attempt(() => http.post(url, { ...options, body: formData }).json<T>()),

  put: <T>(url: string, data?: unknown, options?: Options): Promise<T> =>
    attempt(() => http.put(url, { ...options, json: data }).json<T>()),

  patch: <T>(url: string, data?: unknown, options?: Options): Promise<T> =>
    attempt(() => http.patch(url, { ...options, json: data }).json<T>()),

  delete: <T>(url: string, options?: Options): Promise<T> =>
    attempt(() => http.delete(url, options).json<T>()),
};

export async function requestWebAuthToken(password: string): Promise<WebAuthTokenResponse> {
  const result = await api.post<WebAuthTokenResponse>("auth/token", { password });
  setWebAuthToken(result.token, result.expiresAt);
  return result;
}

export interface SSEEvent<T> {
  event: string;
  data: T;
  id?: string;
}

export interface SSECallbacks<T> {
  onMessage: (event: SSEEvent<T>) => void;
  onError?: (error: Error) => void;
  onOpen?: () => void;
  onClose?: () => void;
}

/**
 * Server-sent events over fetch (so the Authorization header can be sent).
 * Resolves when the stream ends; errors are reported through callbacks.onError,
 * intentional aborts are silent. callbacks.onClose always runs at the end.
 */
export async function sse<T>(
  url: string,
  callbacks: SSECallbacks<T>,
  options?: Options & { signal?: AbortSignal },
): Promise<void> {
  let reader: ReadableStreamDefaultReader<Uint8Array> | undefined;
  try {
    const response = await http.get(url, {
      ...options,
      headers: { ...options?.headers, Accept: "text/event-stream" },
      timeout: false,
    });
    callbacks.onOpen?.();

    reader = response.body?.getReader();
    if (!reader) throw new ApiError("Response body is not readable", 0);

    const decoder = new TextDecoder();
    let pending = "";
    let eventName = "message";
    let dataLines: string[] = [];
    let lastId: string | undefined;

    const flush = () => {
      if (dataLines.length > 0) {
        try {
          const data = JSON.parse(dataLines.join("\n")) as T;
          callbacks.onMessage({ event: eventName, data, id: lastId });
        } catch {
          // Ignore payloads that are not JSON.
        }
      }
      eventName = "message";
      dataLines = [];
      lastId = undefined;
    };

    for (;;) {
      const { done, value } = await reader.read();
      if (done) break;
      pending += decoder.decode(value, { stream: true });

      let newline = pending.indexOf("\n");
      while (newline !== -1) {
        const line = pending.slice(0, newline).replace(/\r$/, "");
        pending = pending.slice(newline + 1);
        newline = pending.indexOf("\n");

        if (line === "") flush();
        else if (line.startsWith("event:")) eventName = line.slice(6).trim();
        else if (line.startsWith("data:")) dataLines.push(line.slice(5).trim());
        else if (line.startsWith("id:")) lastId = line.slice(3).trim();
      }
    }
  } catch (error) {
    const aborted = error instanceof Error && error.name === "AbortError";
    if (!aborted) {
      try {
        await toApiError(error);
      } catch (reported) {
        callbacks.onError?.(reported instanceof Error ? reported : new Error(String(reported)));
      }
    }
  } finally {
    reader?.releaseLock();
    callbacks.onClose?.();
  }
}

export default api;
