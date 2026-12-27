const LAST_ACTIVITY_KEY = 'cg_last_activity';

export const IDLE_TIMEOUT_MS = 60 * 60 * 1000;
const ACTIVITY_WRITE_MS = 5_000;
const IDLE_CHECK_MS = 15_000;

const ACTIVITY_EVENTS = ['pointerdown', 'keydown', 'scroll', 'touchstart', 'mousemove'] as const;

let lastWrite = 0;

export function markActivity(now = Date.now()): void {
  lastWrite = now;
  sessionStorage.setItem(LAST_ACTIVITY_KEY, String(now));
}

export function clearActivity(): void {
  lastWrite = 0;
  sessionStorage.removeItem(LAST_ACTIVITY_KEY);
}

export function lastActivityAt(): number | null {
  const raw = sessionStorage.getItem(LAST_ACTIVITY_KEY);
  if (!raw) {
    return null;
  }
  const value = Number(raw);
  return Number.isFinite(value) ? value : null;
}

export function isIdleExpired(now = Date.now()): boolean {
  const last = lastActivityAt();
  if (last === null) {
    return false;
  }
  return now - last >= IDLE_TIMEOUT_MS;
}

export function startIdleWatch(onIdle: () => void): () => void {
  const onActivity = () => {
    const now = Date.now();
    if (now - lastWrite < ACTIVITY_WRITE_MS) {
      return;
    }
    markActivity(now);
  };

  const checkIdle = () => {
    if (isIdleExpired()) {
      onIdle();
    }
  };

  for (const eventName of ACTIVITY_EVENTS) {
    window.addEventListener(eventName, onActivity, { passive: true });
  }
  document.addEventListener('visibilitychange', checkIdle);
  window.addEventListener('focus', checkIdle);
  const timer = window.setInterval(checkIdle, IDLE_CHECK_MS);
  checkIdle();

  return () => {
    for (const eventName of ACTIVITY_EVENTS) {
      window.removeEventListener(eventName, onActivity);
    }
    document.removeEventListener('visibilitychange', checkIdle);
    window.removeEventListener('focus', checkIdle);
    window.clearInterval(timer);
  };
}
