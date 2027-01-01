/**
 * Calls to the shop assistant, a separate Python service with its own address.
 * It gets its own axios client, so the refresh-and-retry in httpClient does not
 * apply here and withFreshToken() handles an expired token itself.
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

/** A refund waiting for the customer to click Yes or No. The id works once. */
export interface RefundCard {
  id: string;
  items: string;
  ordered_on: string;
  amount_cents: number;
  goes_back: boolean;
  reason: string;
  notes: string[];
}

/** The assistant's answer. The confirmation is missing when no refund is waiting. */
export interface AssistantReply {
  reply: string;
  confirmation?: RefundCard;
}

export type RefundDecision = 'yes' | 'no';

/** True when the assistant did not accept the token, so it did nothing with the request. */
export function isSignInReply(answer: AssistantReply): boolean {
  return answer.reply === SIGN_IN_REPLY;
}

/**
 * Posts to the assistant with the customer's token.
 *
 * When the assistant rejects the token, it answers with the sign-in text rather
 * than an error status. In that case the token is refreshed and the request is
 * sent once more.
 */
async function withFreshToken(path: string, body: Record<string, string>): Promise<AssistantReply> {
  const post = async (accessToken: string | null) => {
    const response = await agentClient.post<AssistantReply>(path, body, { headers: authHeaders(accessToken) });
    return response.data;
  };
  const answer = await post(await ensureAccessToken());
  if (!isSignInReply(answer) || !getRefreshToken()) {
    return answer;
  }
  const refreshed = await refreshAccessTokenNow();
  return refreshed ? post(refreshed) : answer;
}

/** Sends one message and returns the assistant's reply. */
export function chat(message: string, sessionId: string): Promise<AssistantReply> {
  return withFreshToken('/chat', { message, session_id: sessionId });
}

/**
 * Sends the customer's click on the refund card. This is the only call that can
 * file a refund. The assistant files the refund it stored for this card id.
 */
export function decideRefund(
  confirmationId: string,
  decision: RefundDecision,
  sessionId: string,
): Promise<AssistantReply> {
  return withFreshToken('/chat/refund-decision', {
    session_id: sessionId,
    confirmation_id: confirmationId,
    decision,
  });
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
