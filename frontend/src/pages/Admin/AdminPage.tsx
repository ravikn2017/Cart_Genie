import { useEffect, useState, type ReactNode } from 'react';
import InfoOutlined from '@mui/icons-material/InfoOutlined';
import {
  Alert,
  Button,
  ClickAwayListener,
  FormControlLabel,
  IconButton,
  MenuItem,
  Switch,
  Tab,
  Tabs,
  TextField,
  Tooltip,
} from '@mui/material';
import { useAuth } from '@/hooks/useAuth';
import { listAccounts } from '@/services/accountApi';
import { changeUserRole, getAgentTurn, listAgentTurns, listAuditLogs, listUsers } from '@/services/adminApi';
import { getErrorMessage } from '@/services/httpClient';
import { fetchRefundPolicy, updateRefundPolicy } from '@/services/refundApi';
import type { Role, User } from '@/types/auth';
import type { Account, AgentTurn, AgentTurnSummary, AuditLog, RefundPolicy } from '@/types/shop';
import { formatCents, formatWhen, roleLabel } from '@/utils/money';
import styles from './admin.module.css';

const ROLES: Role[] = ['CUSTOMER', 'STORE_MANAGER', 'ADMIN'];

const POLICY_HELP = {
  autoRefundLimit:
    'Percent of the item value the assistant may auto-approve. 0 means every assistant refund waits for a store manager. Staff refunds ignore this.',
  refundWindow:
    'How many days after the order date a paid order can still be refunded. The assistant uses the order created date for this check.',
  allowPartial:
    'When this is on, a refund can return part of one item’s value and the customer keeps the item. When it is off, only a full return is allowed.',
  maxPartial:
    'The largest partial refund allowed, as a percent of that item’s line total. Used only when partial refunds are allowed.',
  refundFollowUps:
    'How many times the assistant may re-ask the same missing refund detail before offering a person. After that offer, one more stall hands the chat off. Default 5.',
  orderFollowUps:
    'How many order clarifying turns a later order agent may take before handoff. Saved now; the shop assistant does not use it yet.',
  customerTerms:
    'The refund and return text customers see on the Returns page, and the terms the assistant quotes when asked about policy.',
} as const;

function FieldInfo({ label, text }: { label: string; text: string }) {
  const [open, setOpen] = useState(false);

  return (
    <ClickAwayListener onClickAway={() => setOpen(false)}>
      <span>
        <Tooltip
          title={text}
          open={open}
          arrow
          placement="top"
          disableHoverListener
          disableFocusListener
          disableTouchListener
          onClose={() => setOpen(false)}
        >
          <IconButton
            size="small"
            aria-label={`About ${label}`}
            aria-expanded={open}
            onClick={() => setOpen((current) => !current)}
          >
            <InfoOutlined fontSize="small" />
          </IconButton>
        </Tooltip>
      </span>
    </ClickAwayListener>
  );
}

function PolicyField({ label, help, children }: { label: string; help: string; children: ReactNode }) {
  return (
    <div className={styles.policyField}>
      {children}
      <FieldInfo label={label} text={help} />
    </div>
  );
}

export default function AdminPage() {
  const { user } = useAuth();
  const [tab, setTab] = useState(0);
  const [users, setUsers] = useState<User[]>([]);
  const [accounts, setAccounts] = useState<Account[]>([]);
  const [logs, setLogs] = useState<AuditLog[]>([]);
  const [turns, setTurns] = useState<AgentTurnSummary[]>([]);
  const [openedTurn, setOpenedTurn] = useState<AgentTurn | null>(null);
  const [policy, setPolicy] = useState<RefundPolicy | null>(null);
  const [limit, setLimit] = useState('');
  const [windowDays, setWindowDays] = useState('');
  const [allowPartial, setAllowPartial] = useState(true);
  const [maxPercent, setMaxPercent] = useState('');
  const [refundFollowUps, setRefundFollowUps] = useState('');
  const [orderFollowUps, setOrderFollowUps] = useState('');
  const [terms, setTerms] = useState('');
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');

  const showPolicy = (nextPolicy: RefundPolicy) => {
    setPolicy(nextPolicy);
    setLimit(String(nextPolicy.autoRefundLimitPercent));
    setWindowDays(String(nextPolicy.refundWindowDays));
    setAllowPartial(nextPolicy.allowPartialRefund);
    setMaxPercent(String(nextPolicy.maxPartialPercent));
    setRefundFollowUps(String(nextPolicy.refundFollowUpLimit));
    setOrderFollowUps(String(nextPolicy.orderFollowUpLimit));
    setTerms(nextPolicy.customerTerms);
  };

  const load = async () => {
    const [nextUsers, nextAccounts, nextLogs, nextPolicy] = await Promise.all([
      listUsers(),
      listAccounts(),
      listAuditLogs(),
      fetchRefundPolicy(),
    ]);
    setUsers(nextUsers);
    setAccounts(nextAccounts);
    setLogs(nextLogs);
    showPolicy(nextPolicy);
    setTurns(await listAgentTurns());
  };

  const openTurn = async (turnId: string) => {
    setError('');
    try {
      setOpenedTurn(await getAgentTurn(turnId));
    } catch (err) {
      setError(getErrorMessage(err));
    }
  };

  useEffect(() => {
    load().catch((err: unknown) => setError(getErrorMessage(err)));
  }, []);

  const onRole = async (person: User, role: Role) => {
    if (person.role === role) {
      return;
    }
    setError('');
    setNotice('');
    try {
      await changeUserRole(person.id, role);
      setNotice('Role saved. It applies on that person’s next login or refresh.');
      await load();
    } catch (err) {
      setError(getErrorMessage(err));
    }
  };

  const savePolicy = async () => {
    const autoPercent = Number(limit);
    const days = Number(windowDays);
    const percent = Number(maxPercent);
    const refundLimit = Number(refundFollowUps);
    const orderLimit = Number(orderFollowUps);
    if (!Number.isInteger(autoPercent) || autoPercent < 0 || autoPercent > 100) {
      setError('Enter an auto-refund percent from 0 to 100.');
      return;
    }
    if (!Number.isInteger(days) || days < 1) {
      setError('Enter a refund window of at least 1 day.');
      return;
    }
    if (!Number.isInteger(percent) || percent < 1 || percent > 100) {
      setError('Enter a max partial percent from 1 to 100.');
      return;
    }
    if (terms.trim().length < 20) {
      setError('Enter customer terms of at least 20 characters.');
      return;
    }
    if (!Number.isInteger(refundLimit) || refundLimit < 1 || refundLimit > 20) {
      setError('Enter a refund follow-up limit from 1 to 20.');
      return;
    }
    if (!Number.isInteger(orderLimit) || orderLimit < 1 || orderLimit > 20) {
      setError('Enter an order follow-up limit from 1 to 20.');
      return;
    }
    setError('');
    try {
      const next = await updateRefundPolicy({
        autoRefundLimitPercent: autoPercent,
        refundWindowDays: days,
        allowPartialRefund: allowPartial,
        maxPartialPercent: percent,
        customerTerms: terms.trim(),
        refundFollowUpLimit: refundLimit,
        orderFollowUpLimit: orderLimit,
      });
      showPolicy(next);
      setNotice('Refund rules saved. Staff refunds do not use them.');
    } catch (err) {
      setError(getErrorMessage(err));
    }
  };

  return (
    <div className={styles.page}>
      <header>
        <p className={styles.kicker}>Admin</p>
        <h1>The back room</h1>
      </header>
      {error ? <Alert severity="error">{error}</Alert> : null}
      {notice ? <Alert severity="success">{notice}</Alert> : null}
      <Tabs value={tab} onChange={(_event, value: number) => setTab(value)}>
        <Tab label="People" />
        <Tab label="Books" />
        <Tab label="Audit" />
        <Tab label="Turns" />
        <Tab label="Policy" />
      </Tabs>
      {tab === 0 ? (
        <div className={styles.list}>
          {users.map((person) => (
            <article key={person.id} className={styles.row}>
              <div>
                <h2>{person.name}</h2>
                <p>{person.email}</p>
              </div>
              <TextField
                select
                label="Role"
                size="small"
                value={person.role}
                disabled={person.id === user?.id}
                onChange={(event) => void onRole(person, event.target.value as Role)}
              >
                {ROLES.map((role) => (
                  <MenuItem key={role} value={role}>{roleLabel(role)}</MenuItem>
                ))}
              </TextField>
            </article>
          ))}
        </div>
      ) : null}
      {tab === 1 ? (
        <div className={styles.list}>
          {accounts.map((account) => (
            <article key={account.id} className={styles.row}>
              <div>
                <h2>{account.code || account.name}</h2>
                <p>{account.kind}{account.userId ? ` · ${account.userId.slice(0, 8)}` : ''}</p>
              </div>
              <strong>{formatCents(account.balanceCents)}</strong>
            </article>
          ))}
        </div>
      ) : null}
      {tab === 2 ? (
        <div className={styles.list}>
          {logs.map((log) => (
            <article key={log.id} className={styles.row}>
              <div>
                <h2>{log.action}</h2>
                <p>{log.actorRole ?? 'Unknown'} · {log.entityType} · {formatWhen(log.createdAt)}</p>
                {log.detail ? <p>{log.detail}</p> : null}
              </div>
            </article>
          ))}
        </div>
      ) : null}
      {tab === 3 ? (
        <div className={styles.turns}>
          <div className={styles.list}>
            {turns.length === 0 ? <p>No saved turns yet.</p> : null}
            {turns.map((turn) => (
              <button
                key={turn.turnId}
                type="button"
                className={`${styles.row} ${styles.turnRow}`}
                onClick={() => void openTurn(turn.turnId)}
              >
                <div>
                  <h2>{formatWhen(turn.turnTime)}</h2>
                  <p>Customer {turn.customerId}</p>
                  <p>Turn {turn.turnId}</p>
                </div>
              </button>
            ))}
          </div>
          {openedTurn ? <TurnRecord turn={openedTurn} /> : null}
        </div>
      ) : null}
      {tab === 4 ? (
        <section className={styles.policy}>
          <p>
            These rules are for a later agent. Staff refunds ignore them.
            {policy
              ? ` Current limit ${policy.autoRefundLimitPercent}% of item value, window ${policy.refundWindowDays} days, partial refunds ${policy.allowPartialRefund ? 'allowed' : 'off'}, max partial ${policy.maxPartialPercent}%, refund follow-ups ${policy.refundFollowUpLimit}, order follow-ups ${policy.orderFollowUpLimit}.`
              : ''}
          </p>
          <PolicyField label="Auto-refund limit" help={POLICY_HELP.autoRefundLimit}>
            <TextField label="Auto-refund limit (% of item value)" value={limit} onChange={(event) => setLimit(event.target.value)} />
          </PolicyField>
          <PolicyField label="Refund window" help={POLICY_HELP.refundWindow}>
            <TextField label="Refund window (days)" value={windowDays} onChange={(event) => setWindowDays(event.target.value)} />
          </PolicyField>
          <PolicyField label="Allow partial refunds" help={POLICY_HELP.allowPartial}>
            <FormControlLabel
              control={<Switch checked={allowPartial} onChange={(event) => setAllowPartial(event.target.checked)} />}
              label="Allow partial refunds"
            />
          </PolicyField>
          <PolicyField label="Max partial percent" help={POLICY_HELP.maxPartial}>
            <TextField
              label="Max partial percent"
              value={maxPercent}
              disabled={!allowPartial}
              onChange={(event) => setMaxPercent(event.target.value)}
            />
          </PolicyField>
          <PolicyField label="Refund follow-up limit" help={POLICY_HELP.refundFollowUps}>
            <TextField
              label="Refund follow-up limit"
              value={refundFollowUps}
              onChange={(event) => setRefundFollowUps(event.target.value)}
            />
          </PolicyField>
          <PolicyField label="Order follow-up limit" help={POLICY_HELP.orderFollowUps}>
            <TextField
              label="Order follow-up limit"
              value={orderFollowUps}
              onChange={(event) => setOrderFollowUps(event.target.value)}
            />
          </PolicyField>
          <PolicyField label="Customer refund and return terms" help={POLICY_HELP.customerTerms}>
            <TextField
              label="Customer refund and return terms"
              value={terms}
              onChange={(event) => setTerms(event.target.value)}
              multiline
              minRows={6}
            />
          </PolicyField>
          <Button variant="contained" onClick={() => void savePolicy()}>Save rules</Button>
        </section>
      ) : null}
    </div>
  );
}

function TurnRecord({ turn }: { turn: AgentTurn }) {
  const parsed = parseRecord(turn.record);

  return (
    <section className={styles.record}>
      <h2>Opened turn</h2>
      <p>Customer {turn.customerId}</p>
      <p>Turn {turn.turnId}</p>
      {parsed ? (
        <>
          <RecordBlock title="Context" value={parsed.context} />
          <RecordBlock title="Tool calls" value={parsed.tool_calls} />
          <RecordBlock title="Refund" value={parsed.refund} />
          <RecordBlock title="Blocked by" value={parsed.blocked_by} />
          <RecordBlock title="Findings" value={parsed.findings} />
          <RecordBlock title="Reply" value={parsed.reply} />
        </>
      ) : (
        <pre>{turn.record}</pre>
      )}
    </section>
  );
}

function RecordBlock({ title, value }: { title: string; value: unknown }) {
  return (
    <div className={styles.recordBlock}>
      <h3>{title}</h3>
      <pre>{formatRecordValue(value)}</pre>
    </div>
  );
}

function parseRecord(text: string): Record<string, unknown> | null {
  try {
    const value = JSON.parse(text) as unknown;
    if (value && typeof value === 'object' && !Array.isArray(value)) {
      return value as Record<string, unknown>;
    }
    return null;
  } catch {
    return null;
  }
}

function formatRecordValue(value: unknown): string {
  if (value == null || value === '') {
    return 'None';
  }
  if (typeof value === 'string') {
    return value;
  }
  return JSON.stringify(value, null, 2);
}
