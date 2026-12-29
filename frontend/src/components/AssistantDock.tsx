import CloseIcon from '@mui/icons-material/Close';
import { IconButton } from '@mui/material';
import { useEffect, useState } from 'react';
import { useLocation } from 'react-router-dom';
import AssistantChat from '@/components/AssistantChat';
import { useAssistant } from '@/hooks/useAssistant';
import { useAuth } from '@/hooks/useAuth';
import styles from './assistantDock.module.css';

/** The lamp icon used on the button and in the panel header. */
function LampMark({ className }: { className: string }) {
  return (
    <svg className={className} viewBox="0 0 48 48" aria-hidden="true">
      <path fill="#e4b15a" d="M14 22h10l-1 10H15.2z" />
      <path fill="none" stroke="#f6efe4" strokeWidth="1.8" d="M16.5 22c0-2.4 1.6-4 3.5-4s3.5 1.6 3.5 4" />
      <path fill="#e4b15a" d="M30 14c8 1 12 8 8 16-6 2-12-2-14-8 4 1 8 0 10-3-4 1-8-1-8-5 2 2 4 2 4 0z" />
    </svg>
  );
}

/**
 * The floating assistant button and the chat panel it opens. Customers see it on
 * shop pages. It is hidden on the home, sign-in, and full assistant pages.
 */
export default function AssistantDock() {
  const location = useLocation();
  const { user } = useAuth();
  const { startVisit, startFresh, messages, isThinking } = useAssistant();
  const conversationStarted = messages.some((message) => message.role === 'user');
  // The same handoff check as in AssistantChat.
  const handedOff = messages.some(
    (message) => message.role === 'assistant' && message.text.includes('Please call') && message.text.includes('mention session'),
  );
  const [open, setOpen] = useState(false);
  const hidden = (
    user?.role !== 'CUSTOMER'
    || location.pathname === '/'
    || location.pathname === '/assistant'
    || location.pathname === '/login'
    || location.pathname === '/register'
  );

  // Close the panel on hidden pages, so it does not reopen by itself later.
  useEffect(() => {
    if (hidden && open) {
      setOpen(false);
    }
  }, [hidden, open]);

  if (hidden) {
    return null;
  }

  const close = () => {
    setOpen(false);
  };

  const toggle = () => {
    if (open) {
      close();
      return;
    }
    startVisit();
    setOpen(true);
  };

  return (
    <div className={styles.dock}>
      {open ? (
        <section className={styles.panel} aria-label="Shop assistant">
          <header className={styles.header}>
            <div className={styles.identity}>
              <span className={styles.portrait}>
                <LampMark className={styles.portraitMark} />
              </span>
              <div>
                <p className={styles.kicker}>Shop</p>
                <h2 className={styles.title}>Shop assistant</h2>
              </div>
            </div>
            <div className={styles.headerActions}>
              {conversationStarted && !handedOff ? (
                <button
                  type="button"
                  className={styles.newChat}
                  onClick={() => void startFresh()}
                  disabled={isThinking}
                >
                  New chat
                </button>
              ) : null}
              <IconButton aria-label="Close assistant" onClick={close}>
                <CloseIcon />
              </IconButton>
            </div>
          </header>
          <AssistantChat compact />
        </section>
      ) : null}
      <button
        className={styles.launcher}
        type="button"
        aria-label={open ? 'Close shop assistant' : 'Open shop assistant'}
        aria-expanded={open}
        onClick={toggle}
      >
        <LampMark className={styles.mark} />
        <span className={styles.word}>{open ? 'Close' : 'Assistant'}</span>
      </button>
    </div>
  );
}
