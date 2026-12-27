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

export interface ChatMessage {
  id: string;
  role: 'assistant' | 'user';
  text: string;
}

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

const SESSION_KEY = 'cg_assistant_session';
const MESSAGES_KEY = 'cg_assistant_messages';

const AssistantContext = createContext<AssistantContextValue | undefined>(undefined);

function greetingMessages(): ChatMessage[] {
  return [{ id: 'greeting', role: 'assistant', text: GREETING }];
}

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

export function AssistantProvider({ children }: { children: ReactNode }) {
  const { user, isLoading: authLoading } = useAuth();
  const [messages, setMessages] = useState<ChatMessage[]>(loadStoredMessages);
  const [isThinking, setIsThinking] = useState(false);
  const sessionIdRef = useRef<string | null>(sessionStorage.getItem(SESSION_KEY));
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

  const resetLocalVisit = useCallback(() => {
    sessionIdRef.current = null;
    sessionStorage.removeItem(SESSION_KEY);
    sessionStorage.removeItem(MESSAGES_KEY);
    setMessages(greetingMessages());
    setIsThinking(false);
  }, []);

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

  useEffect(() => {
    if (!authLoading && !customer) {
      void endVisit();
    }
  }, [authLoading, customer, endVisit]);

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

export function useAssistant(): AssistantContextValue {
  const context = useContext(AssistantContext);
  if (!context) {
    throw new Error('useAssistant must be used within an AssistantProvider');
  }
  return context;
}
