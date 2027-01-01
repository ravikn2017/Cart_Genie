import { useEffect, useRef, useState, type FormEvent } from 'react';
import { Button, TextField } from '@mui/material';
import RefundConfirmCard from '@/components/RefundConfirmCard';
import { useAssistant } from '@/hooks/useAssistant';
import styles from './assistantChat.module.css';

// Starter questions, shown until the customer sends a message.
const SUGGESTIONS = ['What is in stock?', 'How much is the blue mug?', 'Show my orders', 'What is your return policy?'];

/**
 * True when the assistant has passed the customer to a person. This matches the
 * wording in agent/nodes/handoff.py and file_refund.py, so keep them in step.
 */
function isHandoffReply(text: string): boolean {
  return text.includes('Please call') && text.includes('mention session');
}

/**
 * The chat itself: messages, suggestions, the refund card, and the input box. After a handoff, the
 * input is replaced by a button that starts a new chat.
 *
 * @param compact true inside the dock, which has its own "New chat" button
 */
export default function AssistantChat({ compact = false }: { compact?: boolean }) {
  const { messages, isThinking, refundCard, send, answerRefund, startFresh } = useAssistant();
  const [draft, setDraft] = useState('');
  const endRef = useRef<HTMLDivElement | null>(null);
  const conversationStarted = messages.some((message) => message.role === 'user');
  const handedOff = messages.some((message) => message.role === 'assistant' && isHandoffReply(message.text));

  // Keep the newest message in view.
  useEffect(() => {
    endRef.current?.scrollIntoView({ block: 'end' });
  }, [messages, isThinking, refundCard]);

  const onSubmit = (event: FormEvent) => {
    event.preventDefault();
    const next = draft;
    setDraft('');
    void send(next);
  };

  return (
    <div className={styles.chat}>
      <div className={styles.messages}>
        {messages.map((message) => (
          <p key={message.id} className={message.role === 'user' ? styles.user : styles.assistant}>
            {message.text}
          </p>
        ))}
        {!conversationStarted ? (
          <div className={styles.suggestions}>
            {SUGGESTIONS.map((suggestion) => (
              <button key={suggestion} type="button" className={styles.chip} onClick={() => void send(suggestion)}>
                {suggestion}
              </button>
            ))}
          </div>
        ) : null}
        {isThinking ? (
          <p className={styles.assistant} aria-live="polite" aria-label="Assistant is thinking">
            <span className={styles.dots}>
              <span />
              <span />
              <span />
            </span>
          </p>
        ) : null}
        {refundCard && !handedOff ? (
          <RefundConfirmCard
            card={refundCard}
            disabled={isThinking}
            onAnswer={(decision) => void answerRefund(decision)}
          />
        ) : null}
        <div ref={endRef} />
      </div>
      {handedOff ? (
        <div className={styles.ended}>
          <p>This chat has ended. Start a new chat to ask something else.</p>
          <Button type="button" variant="contained" onClick={() => void startFresh()} disabled={isThinking}>
            Start a new chat
          </Button>
        </div>
      ) : (
        <>
          {conversationStarted && !compact ? (
            <div className={styles.actions}>
              <button type="button" className={styles.fresh} onClick={() => void startFresh()} disabled={isThinking}>
                New chat
              </button>
            </div>
          ) : null}
          <form className={styles.form} onSubmit={onSubmit}>
            <TextField
              value={draft}
              onChange={(event) => setDraft(event.target.value)}
              placeholder="Ask the shop assistant"
              fullWidth
              size="small"
              aria-label="Message the shop assistant"
            />
            <Button type="submit" variant="contained" disabled={isThinking || draft.trim().length === 0}>
              Send
            </Button>
          </form>
        </>
      )}
    </div>
  );
}
