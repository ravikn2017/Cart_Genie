/**
 * Calls to the shop assistant, a separate Python service with its own address.
 * It gets its own axios client, so the refresh-and-retry in httpClient does not
 * apply here and chat() handles an expired token itself.
 */

import axios, { AxiosError } from 'axios';
import { ensureAccessToken, refreshAccessTokenNow } from '@/services/httpClient';
import { getAccessToken, getRefreshToken } from '@/services/tokenStorage';

// Must match SIGN_IN_REPLY in agent/nodes/bind_customer.py.
const SIGN_IN_REPLY = 'Please sign in to use the shop assistant.';

const agentClient = axios.create({
  baseURL: import.meta.env.VITE_AGENT_BASE_URL || 'http://127.0.0.1:8090',
  headers: {
    'Content-Type': 'application/json',
  },
});

function authHeaders(accessToken: string | null): Record<string, string> {
  if (!accessToken) {
    return {};
  }
  return { Authorization: `Bearer ${accessToken}` };
}

async function postChat(message: string, sessionId: string, accessToken: string | null): Promise<string> {
  const response = await agentClient.post<{ reply: string }>(
    '/chat',
    { message, session_id: sessionId },
    { headers: authHeaders(accessToken) },
  );
  return response.data.reply;
}

/**
 * Sends one message and returns the assistant's reply.
 *
 * When the assistant rejects the token, it answers with the sign-in text rather
 * than an error status. In that case the token is refreshed and the message is
 * sent once more.
 */
export async function chat(message: string, sessionId: string): Promise<string> {
  const accessToken = await ensureAccessToken();
  const reply = await postChat(message, sessionId, accessToken);
  if (reply !== SIGN_IN_REPLY || !getRefreshToken()) {
    return reply;
  }
  const refreshed = await refreshAccessTokenNow();
  if (!refreshed) {
    return reply;
  }
  return postChat(message, sessionId, refreshed);
}

/**
 * Tells the assistant that a chat visit is over.
 *
 * @param accessToken token to use when the user has already signed out
 */
export async function endSession(sessionId: string, accessToken?: string | null): Promise<void> {
  const token = accessToken ?? (await ensureAccessToken()) ?? getAccessToken();
  await agentClient.post(
    '/chat/end',
    { session_id: sessionId },
    { headers: authHeaders(token) },
  );
}

/** Turns a failed assistant call into a message for the chat window. */
export function assistantErrorMessage(error: unknown): string {
  if (axios.isAxiosError(error)) {
    const axiosError = error as AxiosError<{ detail?: string }>;
    if (!axiosError.response) {
      return 'The shop assistant is unavailable. Catalog, cart, and pay still work.';
    }
    if (axiosError.response.status === 503) {
      return axiosError.response.data?.detail || 'The assistant could not reply.';
    }
  }
  return 'The assistant could not reply.';
}
