import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useRef,
  useState,
  type ReactNode,
} from 'react';
import { useAuth } from '@/hooks/useAuth';
import {
  assistantErrorMessage,
  chat,
  decideRefund,
  endSession,
  isSignInReply,
  type AssistantReply,
  type RefundCard,
  type RefundDecision,
} from '@/services/assistantApi';
import { getAccessToken } from '@/services/tokenStorage';

/** One message in the chat window. */
export interface ChatMessage {
  id: string;
  role: 'assistant' | 'user';
  text: string;
}

/** What useAssistant() gives a component. */
interface AssistantContextValue {
  messages: ChatMessage[];
  isThinking: boolean;
  /** The refund waiting for a click, or null. */
  refundCard: RefundCard | null;
  send: (text: string) => Promise<void>;
  answerRefund: (decision: RefundDecision) => Promise<void>;
  startVisit: () => void;
  endVisit: () => Promise<void>;
  startFresh: () => Promise<void>;
}

const GREETING =
  'I can answer from the shop catalog, reviews, your orders, and the refund terms. After you click Yes on the refund card, I can file a refund. I cannot place orders or pay.';

// The chat is kept in sessionStorage, so it survives a page reload.
const SESSION_KEY = 'cg_assistant_session';
const MESSAGES_KEY = 'cg_assistant_messages';
const REFUND_CARD_KEY = 'cg_assistant_refund_card';

// Button labels, also shown as the customer's message. Must match DECISION_TEXT in agent/app/main.py.
export const REFUND_YES = 'Yes, file this refund';
export const REFUND_NO = 'No, cancel';

const AssistantContext = createContext<AssistantContextValue | undefined>(undefined);

function greetingMessages(): ChatMessage[] {
  return [{ id: 'greeting', role: 'assistant', text: GREETING }];
}

/** Restores the saved chat, or starts with the greeting if it is missing or damaged. */
function loadStoredMessages(): ChatMessage[] {
  if (!sessionStorage.getItem(SESSION_KEY)) {
    return greetingMessages();
  }
  try {
    const raw = sessionStorage.getItem(MESSAGES_KEY);
    if (!raw) {
      return greetingMessages();
    }
    const parsed = JSON.parse(raw) as ChatMessage[];
    if (!Array.isArray(parsed) || parsed.length === 0) {
      return greetingMessages();
    }
    const messages = parsed.filter((message) => (
      message
      && typeof message.id === 'string'
      && (message.role === 'assistant' || message.role === 'user')
      && typeof message.text === 'string'
    ));
    return messages.length > 0 ? messages : greetingMessages();
  } catch {
    return greetingMessages();
  }
}

function storeMessages(messages: ChatMessage[]): void {
  sessionStorage.setItem(MESSAGES_KEY, JSON.stringify(messages));
}

/** Restores a waiting refund card. The assistant refuses it if it is no longer active. */
function loadStoredCard(): RefundCard | null {
  if (!sessionStorage.getItem(SESSION_KEY)) {
    return null;
  }
  try {
    const card = JSON.parse(sessionStorage.getItem(REFUND_CARD_KEY) ?? 'null') as RefundCard | null;
    return card && typeof card.id === 'string' && Array.isArray(card.notes) ? card : null;
  } catch {
    return null;
  }
}

function isCustomer(role: string | undefined): boolean {
  return role === 'CUSTOMER';
}

/**
 * Holds the shop assistant chat, shared by the assistant page and the floating
 * dock so both show the same conversation.
 *
 * A visit is one conversation with its own session id. Only customers can chat.
 * Signing out ends the visit.
 */
export function AssistantProvider({ children }: { children: ReactNode }) {
  const { user, isLoading: authLoading } = useAuth();
  const [messages, setMessages] = useState<ChatMessage[]>(loadStoredMessages);
  const [isThinking, setIsThinking] = useState(false);
  const [refundCard, setRefundCard] = useState<RefundCard | null>(loadStoredCard);
  const sessionIdRef = useRef<string | null>(sessionStorage.getItem(SESSION_KEY));
  // The customer's last token, needed to close the chat after sign-out clears it.
  const tokenRef = useRef<string | null>(getAccessToken());
  const customer = isCustomer(user?.role);

  useEffect(() => {
    if (customer) {
      tokenRef.current = getAccessToken();
    }
  }, [customer, user]);

  useEffect(() => {
    storeMessages(messages);
  }, [messages]);

  useEffect(() => {
    if (refundCard) {
      sessionStorage.setItem(REFUND_CARD_KEY, JSON.stringify(refundCard));
    } else {
      sessionStorage.removeItem(REFUND_CARD_KEY);
    }
  }, [refundCard]);

  // Forget the chat in this browser and show the greeting again.
  const resetLocalVisit = useCallback(() => {
    sessionIdRef.current = null;
    sessionStorage.removeItem(SESSION_KEY);
    sessionStorage.removeItem(MESSAGES_KEY);
    setMessages(greetingMessages());
    setRefundCard(null);
    setIsThinking(false);
  }, []);

  // Start a visit if there is none. Opening the dock twice keeps the same one.
  const startVisit = useCallback(() => {
    if (!customer) {
      return;
    }
    if (!sessionIdRef.current) {
      const sessionId = crypto.randomUUID();
      sessionIdRef.current = sessionId;
      sessionStorage.setItem(SESSION_KEY, sessionId);
      setMessages((current) => (current.length > 0 ? current : greetingMessages()));
    }
  }, [customer]);

  // Clear the screen first, then tell the agent, so the user does not wait.
  const endVisit = useCallback(async () => {
    const sessionId = sessionIdRef.current;
    const accessToken = getAccessToken() ?? tokenRef.current;
    resetLocalVisit();
    if (!sessionId) {
      return;
    }
    try {
      await endSession(sessionId, accessToken);
    } catch {
      // The agent drops idle sessions on its own if this call fails.
    }
  }, [resetLocalVisit]);

  // End the visit when the customer signs out or a staff member signs in.
  useEffect(() => {
    if (!authLoading && !customer) {
      void endVisit();
    }
  }, [authLoading, customer, endVisit]);

  // Show the user's line at once, then add the reply or an error message.
  const exchange = useCallback(async (text: string, request: () => Promise<AssistantReply>) => {
    const visit = sessionIdRef.current;
    setMessages((current) => [...current, { id: crypto.randomUUID(), role: 'user', text }]);
    setIsThinking(true);
    try {
      const answer = await request();
      if (sessionIdRef.current !== visit) {
        return; // The visit ended while waiting. Do not put its card or reply in the next one.
      }
      setMessages((current) => [
        ...current,
        { id: crypto.randomUUID(), role: 'assistant', text: answer.reply },
      ]);
      // Every accepted answer says which card is active. A rejected token leaves the card as it was.
      if (!isSignInReply(answer)) {
        setRefundCard(answer.confirmation ?? null);
      }
    } catch (error) {
      if (sessionIdRef.current !== visit) {
        return;
      }
      // Keep the card. If the click did arrive, the assistant refuses the same card a second time.
      setMessages((current) => [
        ...current,
        { id: crypto.randomUUID(), role: 'assistant', text: assistantErrorMessage(error) },
      ]);
    } finally {
      if (sessionIdRef.current === visit) {
        setIsThinking(false);
      }
    }
  }, []);

  const send = useCallback(async (text: string) => {
    const trimmed = text.trim();
    if (!trimmed || isThinking || !customer) {
      return;
    }
    startVisit();
    const sessionId = sessionIdRef.current;
    if (!sessionId) {
      return;
    }
    await exchange(trimmed, () => chat(trimmed, sessionId));
  }, [customer, exchange, isThinking, startVisit]);

  // The customer clicked Yes or No on the refund card.
  const answerRefund = useCallback(async (decision: RefundDecision) => {
    const sessionId = sessionIdRef.current;
    if (!refundCard || isThinking || !customer || !sessionId) {
      return;
    }
    const label = decision === 'yes' ? REFUND_YES : REFUND_NO;
    await exchange(label, () => decideRefund(refundCard.id, decision, sessionId));
  }, [customer, exchange, isThinking, refundCard]);

  // "New chat": end this visit and start another.
  const startFresh = useCallback(async () => {
    await endVisit();
    startVisit();
  }, [endVisit, startVisit]);

  const value = useMemo(
    () => ({ messages, isThinking, refundCard, send, answerRefund, startVisit, endVisit, startFresh }),
    [messages, isThinking, refundCard, send, answerRefund, startVisit, endVisit, startFresh],
  );

  return <AssistantContext.Provider value={value}>{children}</AssistantContext.Provider>;
}

/** Gives access to the chat. Must be used inside AssistantProvider. */
export function useAssistant(): AssistantContextValue {
  const context = useContext(AssistantContext);
  if (!context) {
    throw new Error('useAssistant must be used within an AssistantProvider');
  }
  return context;
}
