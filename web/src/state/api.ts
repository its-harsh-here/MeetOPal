/** A failure the server explained with a stable code, or `offline` when it could not be reached. */
export class ApiError extends Error {
  readonly code: string;
  constructor(code: string) {
    super(code);
    this.code = code;
  }
}

export async function api<T = void>(method: string, path: string, body?: unknown): Promise<T> {
  let response: Response;
  try {
    response = await fetch(`/api${path}`, {
      method,
      ...(body === undefined
        ? {}
        : { headers: { "Content-Type": "application/json" }, body: JSON.stringify(body) }),
    });
  } catch {
    throw new ApiError("offline");
  }
  if (!response.ok) {
    const problem = await response.json().catch(() => ({}));
    throw new ApiError(typeof problem.code === "string" ? problem.code : "internal");
  }
  return response.status === 204 ? (undefined as T) : response.json();
}

const EXPLANATIONS: Record<string, string> = {
  offline: "Can’t reach the server. Check your connection and try again.",
  try_again: "The server is having trouble. Try again in a moment.",
  slow_down: "That was a lot at once. Wait a few seconds and try again.",
  busy: "You can change this after your chat ends.",
  not_available: "This isn’t available any more.",
  connection_limit: "One of you already has 20 connections. Remove one first.",
  suspended: "You can’t chat right now because of reports about this browser.",
  not_found: "We no longer know who this was, so it can’t be done.",
  no_session: "Your session has ended. Start again from the home page.",
};

export function explain(error: unknown): string {
  const code = error instanceof ApiError ? error.code : "internal";
  return EXPLANATIONS[code] ?? "Something went wrong. Try again.";
}
