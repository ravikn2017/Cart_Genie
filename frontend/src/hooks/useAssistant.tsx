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
import { assistantErrorMessage, chat, endSession } from '@/services/assistantApi';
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
  send: (text: string) => Promise<void>;
  startVisit: () => void;
  endVisit: () => Promise<void>;
  startFresh: () => Promise<void>;
}

const GREETING =
  'I can answer from the shop catalog, reviews, your orders, and the refund terms. After you confirm, I can file a refund. I cannot place orders or pay.';

// The chat is kept in sessionStorage, so it survives a page reload.
const SESSION_KEY = 'cg_assistant_session';
const MESSAGES_KEY = 'cg_assistant_messages';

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

  // Forget the chat in this browser and show the greeting again.
  const resetLocalVisit = useCallback(() => {
    sessionIdRef.current = null;
    sessionStorage.removeItem(SESSION_KEY);
    sessionStorage.removeItem(MESSAGES_KEY);
    setMessages(greetingMessages());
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

  // Show the user's message at once, then add the reply or an error message.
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
    const userMessage: ChatMessage = { id: crypto.randomUUID(), role: 'user', text: trimmed };
    setMessages((current) => [...current, userMessage]);
    setIsThinking(true);
    try {
      const reply = await chat(trimmed, sessionId);
      setMessages((current) => [
        ...current,
        { id: crypto.randomUUID(), role: 'assistant', text: reply },
      ]);
    } catch (error) {
      setMessages((current) => [
        ...current,
        { id: crypto.randomUUID(), role: 'assistant', text: assistantErrorMessage(error) },
      ]);
    } finally {
      setIsThinking(false);
    }
  }, [customer, isThinking, startVisit]);

  // "New chat": end this visit and start another.
  const startFresh = useCallback(async () => {
    await endVisit();
    startVisit();
  }, [endVisit, startVisit]);

  const value = useMemo(
    () => ({ messages, isThinking, send, startVisit, endVisit, startFresh }),
    [messages, isThinking, send, startVisit, endVisit, startFresh],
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
