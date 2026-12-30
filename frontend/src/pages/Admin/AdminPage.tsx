import { useEffect, useMemo, useState, type ReactNode } from 'react';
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
import { listAccounts, listLedger } from '@/services/accountApi';
import { changeUserRole, getAgentTurn, listAgentTurns, listAuditLogs, listUsers } from '@/services/adminApi';
import { getErrorMessage } from '@/services/httpClient';
import { fetchRefundPolicy, setAgentRefunds, updateRefundPolicy } from '@/services/refundApi';
import type { Role, User } from '@/types/auth';
import type { Account, AgentTurn, AgentTurnSummary, AuditLog, LedgerEntry, RefundPolicy } from '@/types/shop';
import { formatCents, formatWhen, roleLabel, statusLabel } from '@/utils/money';
import styles from './admin.module.css';

const ROLES: Role[] = ['CUSTOMER', 'STORE_MANAGER', 'ADMIN'];
const TURN_PAGE_SIZE = 10;
const AUDIT_PAGE_SIZE = 20;

/** The time filter on the Audit and Turns tabs. "date" means one chosen day. */
type TurnRange = '24h' | '48h' | 'date';

// The help text behind each info button on the Policy tab.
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
  cleanReviews:
    'How many reviews a product needs before its record can count as clean. On a clean record the assistant suggests a return for a full refund, and any partial refund waits for a store manager. The customer’s own review is not counted. 0 turns this rule off. Default 3.',
  cleanRating:
    'The lowest rating a product with a clean record may have. One review below this gives the normal partial refund offer. From 1 to 5. Default 4.',
  unresolvedTurns:
    'How many messages in a row the assistant may leave unanswered before it hands the customer to a person. Refund chats use the refund follow-up limit instead. From 2 to 5. Default 3.',
  customerTerms:
    'The refund and return text customers see on the Returns page, and the terms the assistant quotes when asked about policy.',
  agentRefunds:
    'When this is off, the assistant cannot file a new refund. Chat still works. Staff refunds ignore this switch. Save rules does not change it.',
} as const;

/** An info button that shows help on click, so it also works on touch screens. */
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

/** Puts an info button beside a policy field. */
function PolicyField({ label, help, children }: { label: string; help: string; children: ReactNode }) {
  return (
    <div className={styles.policyField}>
      {children}
      <FieldInfo label={label} text={help} />
    </div>
  );
}

/**
 * A list of accounts on the Accounts tab. Opening one shows its transfers, with
 * money out under Debit and money in under Credit.
 */
function AccountGroup({
  title,
  accounts,
  ledger,
  accountsById,
  openedAccountId,
  onToggle,
}: {
  title: string;
  accounts: Account[];
  ledger: LedgerEntry[];
  accountsById: Map<string, Account>;
  openedAccountId: string | null;
  onToggle: (accountId: string | null) => void;
}) {
  return (
    <section className={styles.bookSection}>
      <h2>{title}</h2>
      {accounts.map((account) => {
        const open = openedAccountId === account.id;
        const entries = ledger.filter(
          (entry) => entry.fromAccountId === account.id || entry.toAccountId === account.id,
        );
        return (
          <article key={account.id} className={styles.ledgerGroup}>
            <button
              type="button"
              className={styles.ledgerHead}
              aria-expanded={open}
              onClick={() => onToggle(open ? null : account.id)}
            >
              <div>
                <h3>{accountTitle(account)}</h3>
                <p>
                  {account.kind === 'PLATFORM' ? 'Platform' : 'Customer wallet'}
                  {account.userId ? ` · ${account.userId.slice(0, 8)}` : ''}
                  {` · ${entries.length} ${entries.length === 1 ? 'entry' : 'entries'}`}
                </p>
              </div>
              <strong>{formatCents(account.balanceCents)}</strong>
            </button>
            {open ? (
              <div className={styles.ledgerBody}>
                {entries.length === 0 ? <p>No transfers on this account.</p> : null}
                {entries.length > 0 ? (
                  <div className={styles.ledgerTable} role="table" aria-label={`${accountTitle(account)} ledger`}>
                    <div className={styles.ledgerCols} role="row">
                      <span>When</span>
                      <span>Particulars</span>
                      <span>Debit</span>
                      <span>Credit</span>
                    </div>
                    {entries.map((entry) => {
                      const incoming = entry.toAccountId === account.id;
                      return (
                        <div key={entry.id} className={styles.ledgerLine} role="row">
                          <span>{formatWhen(entry.createdAt)}</span>
                          <span>{ledgerParticulars(entry, account, accountsById)}</span>
                          <span>{incoming ? '' : formatCents(entry.amountCents)}</span>
                          <span>{incoming ? formatCents(entry.amountCents) : ''}</span>
                        </div>
                      );
                    })}
                  </div>
                ) : null}
              </div>
            ) : null}
          </article>
        );
      })}
    </section>
  );
}

/**
 * The admin page, with five tabs: People, Accounts, Audit, Turns, and Policy.
 * All the data is loaded at once, and the filters and pages work in the browser.
 */
export default function AdminPage() {
  const { user } = useAuth();
  const [tab, setTab] = useState(0);
  const [users, setUsers] = useState<User[]>([]);
  const [accounts, setAccounts] = useState<Account[]>([]);
  const [ledger, setLedger] = useState<LedgerEntry[]>([]);
  const [openedAccountId, setOpenedAccountId] = useState<string | null>(null);
  const [logs, setLogs] = useState<AuditLog[]>([]);
  // Turns tab.
  const [turns, setTurns] = useState<AgentTurnSummary[]>([]);
  const [openedTurn, setOpenedTurn] = useState<AgentTurn | null>(null);
  const [turnRange, setTurnRange] = useState<TurnRange>('24h');
  const [turnDate, setTurnDate] = useState(() => todayDateValue());
  const [turnPage, setTurnPage] = useState(1);
  // Audit tab.
  const [auditRange, setAuditRange] = useState<TurnRange>('24h');
  const [auditDate, setAuditDate] = useState(() => todayDateValue());
  const [auditPage, setAuditPage] = useState(1);
  const [openedLogId, setOpenedLogId] = useState<string | null>(null);
  // Policy tab. "policy" is the saved version. The rest are the form's values, with
  // numbers kept as text while the admin types.
  const [policy, setPolicy] = useState<RefundPolicy | null>(null);
  const [limit, setLimit] = useState('');
  const [windowDays, setWindowDays] = useState('');
  const [allowPartial, setAllowPartial] = useState(true);
  const [maxPercent, setMaxPercent] = useState('');
  const [refundFollowUps, setRefundFollowUps] = useState('');
  const [orderFollowUps, setOrderFollowUps] = useState('');
  const [unresolvedTurns, setUnresolvedTurns] = useState('');
  const [cleanReviews, setCleanReviews] = useState('');
  const [cleanRating, setCleanRating] = useState('');
  const [terms, setTerms] = useState('');
  const [agentRefundsEnabled, setAgentRefundsEnabled] = useState(false);
  const [switchReason, setSwitchReason] = useState('');
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');
  // Lookups and totals worked out from the loaded data.
  const peopleById = useMemo(() => {
    const next = new Map<string, User>();
    users.forEach((person) => next.set(person.id, person));
    return next;
  }, [users]);
  const accountsById = useMemo(() => {
    const next = new Map<string, Account>();
    accounts.forEach((account) => next.set(account.id, account));
    return next;
  }, [accounts]);
  const platformAccounts = useMemo(
    () => accounts.filter((account) => account.kind === 'PLATFORM'),
    [accounts],
  );
  const customerAccounts = useMemo(
    () => accounts.filter((account) => account.kind === 'CUSTOMER'),
    [accounts],
  );
  const openingFloat = platformAccounts.find((account) => account.code === 'OPENING_FLOAT');
  const platformCash = platformAccounts.find((account) => account.code === 'PLATFORM_CASH');
  const customerWalletCents = customerAccounts.reduce((sum, account) => sum + account.balanceCents, 0);
  const filteredTurns = useMemo(
    () => filterTurns(turns, turnRange, turnDate),
    [turns, turnRange, turnDate],
  );
  const turnPageCount = Math.max(1, Math.ceil(filteredTurns.length / TURN_PAGE_SIZE));
  // Stay on a real page when a filter makes the list shorter.
  const currentTurnPage = Math.min(turnPage, turnPageCount);
  const pagedTurns = useMemo(() => {
    const start = (currentTurnPage - 1) * TURN_PAGE_SIZE;
    return filteredTurns.slice(start, start + TURN_PAGE_SIZE);
  }, [filteredTurns, currentTurnPage]);
  const visits = useMemo(() => groupTurnsByVisit(pagedTurns), [pagedTurns]);
  const filteredLogs = useMemo(
    () => filterLogs(logs, auditRange, auditDate),
    [logs, auditRange, auditDate],
  );
  const auditPageCount = Math.max(1, Math.ceil(filteredLogs.length / AUDIT_PAGE_SIZE));
  const currentAuditPage = Math.min(auditPage, auditPageCount);
  const pagedLogs = useMemo(() => {
    const start = (currentAuditPage - 1) * AUDIT_PAGE_SIZE;
    return filteredLogs.slice(start, start + AUDIT_PAGE_SIZE);
  }, [filteredLogs, currentAuditPage]);
  const auditDays = useMemo(() => groupLogsByDay(pagedLogs), [pagedLogs]);

  // Copy a saved policy into the form.
  const showPolicy = (nextPolicy: RefundPolicy) => {
    setPolicy(nextPolicy);
    setLimit(String(nextPolicy.autoRefundLimitPercent));
    setWindowDays(String(nextPolicy.refundWindowDays));
    setAllowPartial(nextPolicy.allowPartialRefund);
    setMaxPercent(String(nextPolicy.maxPartialPercent));
    setRefundFollowUps(String(nextPolicy.refundFollowUpLimit));
    setOrderFollowUps(String(nextPolicy.orderFollowUpLimit));
    setUnresolvedTurns(String(nextPolicy.unresolvedHandoffTurns));
    setCleanReviews(String(nextPolicy.cleanRecordMinReviews));
    setCleanRating(String(nextPolicy.cleanRecordMinRating));
    setTerms(nextPolicy.customerTerms);
    setAgentRefundsEnabled(Boolean(nextPolicy.agentRefundsEnabled));
  };

  // Load every tab. The ledger is loaded separately, so if it fails the other tabs
  // still work.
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
    try {
      setLedger(await listLedger());
    } catch (err) {
      setLedger([]);
      setError(getErrorMessage(err));
    }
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

  // A new filter starts from page 1.
  useEffect(() => {
    setTurnPage(1);
  }, [turnRange, turnDate]);

  useEffect(() => {
    setAuditPage(1);
    setOpenedLogId(null);
  }, [auditRange, auditDate]);

  // Close the opened turn when the filter hides it.
  useEffect(() => {
    if (openedTurn && !filteredTurns.some((turn) => turn.turnId === openedTurn.turnId)) {
      setOpenedTurn(null);
    }
  }, [filteredTurns, openedTurn]);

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

  // Check each field, then save the rules together.
  const savePolicy = async () => {
    const autoPercent = Number(limit);
    const days = Number(windowDays);
    const percent = Number(maxPercent);
    const refundLimit = Number(refundFollowUps);
    const orderLimit = Number(orderFollowUps);
    const handoffTurns = Number(unresolvedTurns);
    const minReviews = Number(cleanReviews);
    const minRating = Number(cleanRating);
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
    if (!Number.isInteger(handoffTurns) || handoffTurns < 2 || handoffTurns > 5) {
      setError('Enter unanswered turns before handoff from 2 to 5.');
      return;
    }
    // An empty box becomes 0, which would silently turn the rule off.
    if (cleanReviews.trim() === '' || !Number.isInteger(minReviews) || minReviews < 0 || minReviews > 100) {
      setError('Enter clean record reviews from 0 to 100.');
      return;
    }
    if (!Number.isInteger(minRating) || minRating < 1 || minRating > 5) {
      setError('Enter a clean record lowest rating from 1 to 5.');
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
        unresolvedHandoffTurns: handoffTurns,
        cleanRecordMinReviews: minReviews,
        cleanRecordMinRating: minRating,
      });
      showPolicy(next);
      setNotice('Refund rules saved. Staff refunds do not use them.');
    } catch (err) {
      setError(getErrorMessage(err));
    }
  };

  // Turn assistant refunds on or off. This is separate from "Save rules" and needs
  // a reason, which goes into the audit log.
  const saveAgentRefunds = async () => {
    if (switchReason.trim().length < 1) {
      setError('Enter a reason for changing assistant refunds.');
      return;
    }
    setError('');
    try {
      const next = await setAgentRefunds(!agentRefundsEnabled, switchReason.trim());
      showPolicy(next);
      setSwitchReason('');
      setNotice(
        next.agentRefundsEnabled
          ? 'Assistant refunds are on.'
          : 'Assistant refunds are off. Chat still works.',
      );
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
        <Tab label="Accounts" />
        <Tab label="Audit" />
        <Tab label="Turns" />
        <Tab label="Policy" />
      </Tabs>
      {/* People: change roles. Admins cannot change their own. */}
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
      {/* Accounts: totals, then each account and its transfers. */}
      {tab === 1 ? (
        <div className={styles.books}>
          <div className={styles.bookTotals}>
            <article>
              <p>Opening float</p>
              <strong>{openingFloat ? formatCents(openingFloat.balanceCents) : '—'}</strong>
            </article>
            <article>
              <p>Platform cash</p>
              <strong>{platformCash ? formatCents(platformCash.balanceCents) : '—'}</strong>
            </article>
            <article>
              <p>Customer wallets</p>
              <strong>{formatCents(customerWalletCents)}</strong>
            </article>
          </div>
          <AccountGroup
            title="Platform accounts"
            accounts={platformAccounts}
            ledger={ledger}
            accountsById={accountsById}
            openedAccountId={openedAccountId}
            onToggle={setOpenedAccountId}
          />
          <AccountGroup
            title="Customer accounts"
            accounts={customerAccounts}
            ledger={ledger}
            accountsById={accountsById}
            openedAccountId={openedAccountId}
            onToggle={setOpenedAccountId}
          />
        </div>
      ) : null}
      {/* Audit: recorded actions, grouped by day. */}
      {tab === 2 ? (
        <div className={styles.turnsPane}>
          <div className={styles.turnFilters}>
            <Button
              className={styles.turnRangeButton}
              size="small"
              variant={auditRange === '24h' ? 'contained' : 'outlined'}
              onClick={() => setAuditRange('24h')}
            >
              Last 24 hours
            </Button>
            <Button
              className={styles.turnRangeButton}
              size="small"
              variant={auditRange === '48h' ? 'contained' : 'outlined'}
              onClick={() => setAuditRange('48h')}
            >
              Last 48 hours
            </Button>
            <TextField
              className={styles.turnDate}
              size="small"
              type="date"
              value={auditDate}
              onChange={(event) => {
                setAuditDate(event.target.value);
                setAuditRange('date');
              }}
              inputProps={{ 'aria-label': 'Audit date' }}
            />
            <p>{filteredLogs.length} {filteredLogs.length === 1 ? 'event' : 'events'}</p>
          </div>
          {logs.length === 0 ? <p>No audit events yet.</p> : null}
          {logs.length > 0 && filteredLogs.length === 0 ? <p>No audit events in this time range.</p> : null}
          {auditDays.map((day) => (
            <section key={day.key} className={styles.auditDay}>
              <h2>{day.label}</h2>
              <div className={styles.auditTable} role="table" aria-label={`Audit events on ${day.label}`}>
                <div className={styles.auditHead} role="row">
                  <span>Time</span>
                  <span>Event</span>
                  <span>Who</span>
                  <span>Summary</span>
                </div>
                {day.logs.map((log) => {
                  const open = openedLogId === log.id;
                  return (
                    <div key={log.id} className={styles.auditBlock}>
                      <button
                        type="button"
                        className={`${styles.auditRow}${open ? ` ${styles.auditRowOpen}` : ''}`}
                        aria-expanded={open}
                        onClick={() => setOpenedLogId(open ? null : log.id)}
                      >
                        <span>{formatClock(log.createdAt)}</span>
                        <strong>{auditActionLabel(log.action)}</strong>
                        <span>{auditWho(log)}</span>
                        <span>{auditSummary(log)}</span>
                      </button>
                      {open ? (
                        <div className={styles.auditDetail}>
                          <p>{log.entityType}{log.entityId ? ` · ${log.entityId}` : ''}</p>
                          {log.detail ? <p>{log.detail}</p> : <p>No extra detail.</p>}
                        </div>
                      ) : null}
                    </div>
                  );
                })}
              </div>
            </section>
          ))}
          {auditPageCount > 1 ? (
            <div className={styles.pager}>
              <Button size="small" disabled={currentAuditPage <= 1} onClick={() => setAuditPage(currentAuditPage - 1)}>
                Previous
              </Button>
              <span>Page {currentAuditPage} of {auditPageCount}</span>
              <Button
                size="small"
                disabled={currentAuditPage >= auditPageCount}
                onClick={() => setAuditPage(currentAuditPage + 1)}
              >
                Next
              </Button>
            </div>
          ) : null}
        </div>
      ) : null}
      {/* Turns: assistant chats, grouped by visit. */}
      {tab === 3 ? (
        <div className={styles.turnsPane}>
          <div className={styles.turnFilters}>
            <Button
              className={styles.turnRangeButton}
              size="small"
              variant={turnRange === '24h' ? 'contained' : 'outlined'}
              onClick={() => setTurnRange('24h')}
            >
              Last 24 hours
            </Button>
            <Button
              className={styles.turnRangeButton}
              size="small"
              variant={turnRange === '48h' ? 'contained' : 'outlined'}
              onClick={() => setTurnRange('48h')}
            >
              Last 48 hours
            </Button>
            <TextField
              className={styles.turnDate}
              size="small"
              type="date"
              value={turnDate}
              onChange={(event) => {
                setTurnDate(event.target.value);
                setTurnRange('date');
              }}
              inputProps={{ 'aria-label': 'Past date' }}
            />
            <p>{filteredTurns.length} {filteredTurns.length === 1 ? 'turn' : 'turns'}</p>
          </div>
        <div className={styles.turns}>
          <div className={styles.list}>
            {turns.length === 0 ? <p>No saved turns yet.</p> : null}
            {turns.length > 0 && filteredTurns.length === 0 ? <p>No turns in this time range.</p> : null}
            {visits.map((visit) => (
              <section key={visit.sessionId} className={styles.visit}>
                <h2>
                  Visit, {formatVisitTime(visit.startedAt)}
                  {visit.turns.length > 1 ? ` · ${visit.turns.length} messages in this visit` : ''}
                </h2>
                {visit.turns.map((turn) => {
                  const selected = openedTurn?.turnId === turn.turnId;
                  return (
                    <div key={turn.turnId} className={styles.turnBlock}>
                      <button
                        type="button"
                        className={`${styles.row} ${styles.turnRow}${selected ? ` ${styles.turnRowOpen}` : ''}`}
                        aria-expanded={selected}
                        onClick={() => void openTurn(turn.turnId)}
                      >
                        <div>
                          <h2>{formatWhen(turn.turnTime)}</h2>
                          <p>{customerLabel(peopleById.get(turn.customerId), turn.customerId)}</p>
                          {turn.customerMessage ? <p>Asked: {turn.customerMessage}</p> : null}
                        </div>
                      </button>
                      {/* Small screens show the record here. Wide screens show it at the side. */}
                      {selected && openedTurn ? (
                        <div className={styles.turnDetailInline}>
                          <TurnRecord
                            turn={openedTurn}
                            person={peopleById.get(openedTurn.customerId)}
                          />
                        </div>
                      ) : null}
                    </div>
                  );
                })}
              </section>
            ))}
            {turnPageCount > 1 ? (
              <div className={styles.pager}>
                <Button size="small" disabled={currentTurnPage <= 1} onClick={() => setTurnPage(currentTurnPage - 1)}>
                  Previous
                </Button>
                <span>Page {currentTurnPage} of {turnPageCount}</span>
                <Button
                  size="small"
                  disabled={currentTurnPage >= turnPageCount}
                  onClick={() => setTurnPage(currentTurnPage + 1)}
                >
                  Next
                </Button>
              </div>
            ) : null}
          </div>
          <aside className={styles.turnDetailSide}>
            {openedTurn ? (
              <TurnRecord
                turn={openedTurn}
                person={peopleById.get(openedTurn.customerId)}
              />
            ) : (
              <p className={styles.turnHint}>Select a turn to see the details.</p>
            )}
          </aside>
        </div>
        </div>
      ) : null}
      {/* Policy: the rules for assistant refunds. */}
      {tab === 4 ? (
        <section className={styles.policy}>
          <p>
            These rules apply to assistant refunds. Staff refunds ignore them.
            {policy
              ? ` Current limit ${policy.autoRefundLimitPercent}% of item value, window ${policy.refundWindowDays} days, partial refunds ${policy.allowPartialRefund ? 'allowed' : 'off'}, max partial ${policy.maxPartialPercent}%, refund follow-ups ${policy.refundFollowUpLimit}, order follow-ups ${policy.orderFollowUpLimit}, unanswered turns before handoff ${policy.unresolvedHandoffTurns}, clean record ${policy.cleanRecordMinReviews > 0 ? `${policy.cleanRecordMinReviews}+ reviews with none below ${policy.cleanRecordMinRating} stars` : 'rule off'}. Assistant refunds are ${policy.agentRefundsEnabled ? 'on' : 'off'}.`
              : ''}
          </p>
          <PolicyField label="Assistant refunds" help={POLICY_HELP.agentRefunds}>
            <FormControlLabel
              control={<Switch checked={agentRefundsEnabled} disabled />}
              label={agentRefundsEnabled ? 'Assistant refunds on' : 'Assistant refunds off'}
            />
          </PolicyField>
          <TextField
            size="small"
            label="Reason for changing assistant refunds"
            value={switchReason}
            onChange={(event) => setSwitchReason(event.target.value)}
          />
          <Button variant="outlined" onClick={() => void saveAgentRefunds()}>
            {agentRefundsEnabled ? 'Turn assistant refunds off' : 'Turn assistant refunds on'}
          </Button>
          <div className={styles.policyGrid}>
            <PolicyField label="Auto-refund limit" help={POLICY_HELP.autoRefundLimit}>
              <TextField size="small" label="Auto-refund limit (% of item value)" value={limit} onChange={(event) => setLimit(event.target.value)} />
            </PolicyField>
            <PolicyField label="Refund window" help={POLICY_HELP.refundWindow}>
              <TextField size="small" label="Refund window (days)" value={windowDays} onChange={(event) => setWindowDays(event.target.value)} />
            </PolicyField>
            <PolicyField label="Allow partial refunds" help={POLICY_HELP.allowPartial}>
              <FormControlLabel
                control={<Switch checked={allowPartial} onChange={(event) => setAllowPartial(event.target.checked)} />}
                label="Allow partial refunds"
              />
            </PolicyField>
            <PolicyField label="Max partial percent" help={POLICY_HELP.maxPartial}>
              <TextField
                size="small"
                label="Max partial percent"
                value={maxPercent}
                disabled={!allowPartial}
                onChange={(event) => setMaxPercent(event.target.value)}
              />
            </PolicyField>
            <PolicyField label="Refund follow-up limit" help={POLICY_HELP.refundFollowUps}>
              <TextField
                size="small"
                label="Refund follow-up limit"
                value={refundFollowUps}
                onChange={(event) => setRefundFollowUps(event.target.value)}
              />
            </PolicyField>
            <PolicyField label="Order follow-up limit" help={POLICY_HELP.orderFollowUps}>
              <TextField
                size="small"
                label="Order follow-up limit"
                value={orderFollowUps}
                onChange={(event) => setOrderFollowUps(event.target.value)}
              />
            </PolicyField>
            <PolicyField label="Unanswered turns before handoff" help={POLICY_HELP.unresolvedTurns}>
              <TextField
                size="small"
                label="Unanswered turns before handoff (2 to 5)"
                value={unresolvedTurns}
                onChange={(event) => setUnresolvedTurns(event.target.value)}
              />
            </PolicyField>
            <PolicyField label="Clean record reviews" help={POLICY_HELP.cleanReviews}>
              <TextField
                size="small"
                label="Clean record: minimum reviews (0 = off)"
                value={cleanReviews}
                onChange={(event) => setCleanReviews(event.target.value)}
              />
            </PolicyField>
            <PolicyField label="Clean record lowest rating" help={POLICY_HELP.cleanRating}>
              <TextField
                size="small"
                label="Clean record: lowest rating (1 to 5)"
                value={cleanRating}
                onChange={(event) => setCleanRating(event.target.value)}
              />
            </PolicyField>
          </div>
          <PolicyField label="Customer refund and return terms" help={POLICY_HELP.customerTerms}>
            <TextField
              size="small"
              label="Customer refund and return terms"
              value={terms}
              onChange={(event) => setTerms(event.target.value)}
              multiline
              minRows={4}
            />
          </PolicyField>
          <Button variant="contained" onClick={() => void savePolicy()}>Save rules</Button>
        </section>
      ) : null}
    </div>
  );
}

/** Shows what the agent recorded for one turn, or the raw text if it cannot be read. */
function TurnRecord({ turn, person }: { turn: AgentTurn; person: User | undefined }) {
  const parsed = parseRecord(turn.record);
  const asked = parsed ? customerAsked(parsed) : '';
  const reply = parsed && typeof parsed.reply === 'string' ? parsed.reply : '';
  const route = parsed ? routeLabel(parsed) : '';
  const shopReads = parsed ? shopReadsLabel(parsed) : '';
  const handoffReason = parsed && typeof parsed.handoff_reason === 'string' ? parsed.handoff_reason : '';
  const refund = parsed?.refund;
  const blockedBy = parsed?.blocked_by;
  const findings = parsed?.findings;

  return (
    <section className={styles.record}>
      <h2>Opened turn</h2>
      <p>{customerLabel(person, turn.customerId)}</p>
      <p>{formatWhen(turn.turnTime)}</p>
      {parsed ? (
        <>
          <RecordBlock title="Customer asked" value={asked || 'None'} />
          <RecordBlock title="Reply" value={reply || 'None'} />
          <RecordBlock title="Route" value={route || 'reply'} />
          {handoffReason ? <RecordBlock title="Handoff reason" value={handoffReason} /> : null}
          <RecordBlock title="Shop reads" value={shopReads || 'ok'} />
          <RecordBlock title="Refund" value={refundSummary(refund)} />
          {hasItems(blockedBy) ? <RecordBlock title="Blocked by" value={blockedBy} /> : null}
          {hasItems(findings) ? <RecordBlock title="Findings" value={findings} /> : null}
        </>
      ) : (
        <pre>{turn.record}</pre>
      )}
      <details className={styles.techIds}>
        <summary>Technical ids</summary>
        <CopyId label="Customer" value={turn.customerId} />
        <CopyId label="Turn" value={turn.turnId} />
        <CopyId label="Visit" value={turn.sessionId} />
      </details>
    </section>
  );
}

/** One titled section of a turn record. */
function RecordBlock({ title, value }: { title: string; value: unknown }) {
  return (
    <div className={styles.recordBlock}>
      <h3>{title}</h3>
      <pre>{formatRecordValue(value)}</pre>
    </div>
  );
}

/** An id with a copy button. */
function CopyId({ label, value }: { label: string; value: string }) {
  const [copied, setCopied] = useState(false);

  const copy = async () => {
    try {
      await navigator.clipboard.writeText(value);
      setCopied(true);
    } catch {
      setCopied(false);
    }
  };

  return (
    <p className={styles.copyId}>
      <span>{label} {value}</span>
      <Button size="small" onClick={() => void copy()}>{copied ? 'Copied' : 'Copy'}</Button>
    </p>
  );
}

/** Reads the record's JSON, or returns null if it is not a JSON object. */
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

/** Turns any recorded value into text. */
function formatRecordValue(value: unknown): string {
  if (value == null || value === '') {
    return 'None';
  }
  if (typeof value === 'string') {
    return value;
  }
  return JSON.stringify(value, null, 2);
}

/** Shows a name and email, or the end of the id for an unknown customer. */
function customerLabel(person: User | undefined, customerId: string): string {
  if (person) {
    return `${person.name} · ${person.email}`;
  }
  return `Unknown customer · …${customerId.slice(-12)}`;
}

function formatVisitTime(value: string): string {
  return new Intl.DateTimeFormat(undefined, { timeStyle: 'short' }).format(new Date(value));
}

/** Gives platform accounts a readable name. */
function accountTitle(account: Account): string {
  if (account.code === 'OPENING_FLOAT') {
    return 'Opening float';
  }
  if (account.code === 'PLATFORM_CASH') {
    return 'Platform cash';
  }
  return account.name;
}

/** Describes a transfer as seen from one account, such as "Payment from Ada". */
function ledgerParticulars(
  entry: LedgerEntry,
  account: Account,
  accountsById: Map<string, Account>,
): string {
  const incoming = entry.toAccountId === account.id;
  const otherId = incoming ? entry.fromAccountId : entry.toAccountId;
  const other = accountsById.get(otherId);
  const otherName = other ? accountTitle(other) : 'another account';
  const reason = statusLabel(entry.reason);
  const order = entry.orderId ? ` · order …${entry.orderId.slice(-4)}` : '';
  return incoming
    ? `${reason} from ${otherName}${order}`
    : `${reason} to ${otherName}${order}`;
}

function todayDateValue(): string {
  return localDateKey(new Date().toISOString());
}

/** Returns the local date as YYYY-MM-DD, the format date inputs use. */
function localDateKey(value: string): string {
  const date = new Date(value);
  const year = date.getFullYear();
  const month = String(date.getMonth() + 1).padStart(2, '0');
  const day = String(date.getDate()).padStart(2, '0');
  return `${year}-${month}-${day}`;
}

/** Keeps turns from the last 24 or 48 hours, or from one local day. */
function filterTurns(turns: AgentTurnSummary[], range: TurnRange, date: string): AgentTurnSummary[] {
  if (range === 'date') {
    return turns.filter((turn) => localDateKey(turn.turnTime) === date);
  }
  const hours = range === '48h' ? 48 : 24;
  const cutoff = Date.now() - hours * 60 * 60 * 1000;
  return turns.filter((turn) => new Date(turn.turnTime).getTime() >= cutoff);
}

/** The same filter for audit rows. */
function filterLogs(logs: AuditLog[], range: TurnRange, date: string): AuditLog[] {
  if (range === 'date') {
    return logs.filter((log) => localDateKey(log.createdAt) === date);
  }
  const hours = range === '48h' ? 48 : 24;
  const cutoff = Date.now() - hours * 60 * 60 * 1000;
  return logs.filter((log) => new Date(log.createdAt).getTime() >= cutoff);
}

/** Groups audit rows under a heading for each local day. */
function groupLogsByDay(logs: AuditLog[]): { key: string; label: string; logs: AuditLog[] }[] {
  const groups = new Map<string, AuditLog[]>();
  logs.forEach((log) => {
    const key = localDateKey(log.createdAt);
    const current = groups.get(key) ?? [];
    current.push(log);
    groups.set(key, current);
  });
  return [...groups.entries()].map(([key, dayLogs]) => ({
    key,
    // Midday, so the time zone cannot shift the date to another day.
    label: new Intl.DateTimeFormat(undefined, { dateStyle: 'full' }).format(new Date(`${key}T12:00:00`)),
    logs: dayLogs,
  }));
}

function formatClock(value: string): string {
  return new Intl.DateTimeFormat(undefined, { timeStyle: 'short' }).format(new Date(value));
}

/** Turns "REFUND_APPROVED" into "Refund Approved". */
function auditActionLabel(action: string): string {
  return action
    .toLowerCase()
    .split('_')
    .map((part) => part.charAt(0).toUpperCase() + part.slice(1))
    .join(' ');
}

/** Shows the role that acted and the kind of record it changed. */
function auditWho(log: AuditLog): string {
  const role = log.actorRole ? log.actorRole.toLowerCase().replace('_', ' ') : 'unknown';
  return `${role} · ${log.entityType.toLowerCase().replace('_', ' ')}`;
}

/** Picks out the useful parts of the detail, such as the amount, order, or SKU. */
function auditSummary(log: AuditLog): string {
  const fields = parseDetail(log.detail);
  const parts: string[] = [];
  const cents = fields.amountCents ?? fields.totalCents ?? fields.priceCents;
  if (cents && /^\d+$/.test(cents)) {
    parts.push(formatCents(Number(cents)));
  }
  if (fields.orderId) {
    parts.push(`order …${fields.orderId.slice(-4)}`);
  }
  if (fields.autoRefundLimitPercent) {
    parts.push(`limit ${fields.autoRefundLimitPercent}%`);
  }
  if (fields.sku) {
    parts.push(fields.sku);
  }
  if (fields.name) {
    parts.push(fields.name);
  }
  if (fields.role) {
    parts.push(fields.role.toLowerCase().replace('_', ' '));
  }
  if (fields.rating) {
    parts.push(`${fields.rating} stars`);
  }
  if (parts.length > 0) {
    return parts.join(' · ');
  }
  return log.detail?.trim() || log.entityType.toLowerCase().replace('_', ' ');
}

/** Reads "key=value, key=value" text into an object. */
function parseDetail(detail: string | null): Record<string, string> {
  const fields: Record<string, string> = {};
  if (!detail) {
    return fields;
  }
  detail.split(',').forEach((part) => {
    const split = part.indexOf('=');
    if (split > 0) {
      fields[part.slice(0, split).trim()] = part.slice(split + 1).trim();
    }
  });
  return fields;
}

/** Groups turns by chat visit. Each visit is timed from its earliest turn listed. */
function groupTurnsByVisit(turns: AgentTurnSummary[]): { sessionId: string; startedAt: string; turns: AgentTurnSummary[] }[] {
  const groups = new Map<string, AgentTurnSummary[]>();
  turns.forEach((turn) => {
    const current = groups.get(turn.sessionId) ?? [];
    current.push(turn);
    groups.set(turn.sessionId, current);
  });
  return [...groups.entries()].map(([sessionId, visitTurns]) => {
    const ordered = [...visitTurns].sort((left, right) => left.turnTime.localeCompare(right.turnTime));
    return {
      sessionId,
      startedAt: ordered[0]?.turnTime ?? visitTurns[0].turnTime,
      turns: [...visitTurns],
    };
  });
}

/**
 * Finds the customer's message. If the record has no message field, it uses the
 * last "human:" line of the saved conversation.
 */
function customerAsked(parsed: Record<string, unknown>): string {
  if (typeof parsed.customer_message === 'string' && parsed.customer_message.trim()) {
    return parsed.customer_message;
  }
  if (typeof parsed.context !== 'string') {
    return '';
  }
  let last = '';
  parsed.context.split('\n').forEach((line) => {
    if (line.startsWith('human: ')) {
      last = line.slice('human: '.length);
    }
  });
  return last;
}

/** Returns the path the agent took. If none was recorded, it is worked out from the turn. */
function routeLabel(parsed: Record<string, unknown>): string {
  if (typeof parsed.route === 'string' && parsed.route) {
    return parsed.route;
  }
  if (Array.isArray(parsed.tool_calls) && parsed.tool_calls.some((call) => isNamedCall(call, 'file_refund_request'))) {
    return 'file_refund';
  }
  if (typeof parsed.reply === 'string' && parsed.reply.includes('mention session')) {
    return 'handoff';
  }
  return 'reply';
}

/** Says whether the agent's calls to the shop API worked, and names one that failed. */
function shopReadsLabel(parsed: Record<string, unknown>): string {
  if (parsed.shop_reads === 'ok') {
    return 'ok';
  }
  if (parsed.shop_reads && typeof parsed.shop_reads === 'object' && !Array.isArray(parsed.shop_reads)) {
    const failed = parsed.shop_reads as { name?: string; status?: number | null };
    if (failed.name) {
      return failed.status == null ? `${failed.name} failed` : `${failed.name} failed (${failed.status})`;
    }
    return 'failed';
  }
  if (Array.isArray(parsed.tool_calls)) {
    const failed = parsed.tool_calls.find((call) => isFailedShopCall(call));
    if (failed && typeof failed === 'object' && failed && 'name' in failed) {
      const status = 'status' in failed ? failed.status : null;
      return status == null ? `${String(failed.name)} failed` : `${String(failed.name)} failed (${String(status)})`;
    }
    return 'ok';
  }
  return 'ok';
}

/** Sums up the refund in one line. Records can use either style of field name. */
function refundSummary(refund: unknown): string {
  if (refund == null || refund === '') {
    return 'none';
  }
  if (typeof refund !== 'object' || Array.isArray(refund)) {
    return formatRecordValue(refund);
  }
  const value = refund as Record<string, unknown>;
  const parts = [
    value.status ? `status ${String(value.status)}` : '',
    value.amount_cents != null ? `amount ${String(value.amount_cents)} cents` : '',
    value.amountCents != null ? `amount ${String(value.amountCents)} cents` : '',
    value.refund_id ? `refund ${String(value.refund_id)}` : '',
    value.id ? `refund ${String(value.id)}` : '',
    value.order_id ? `order ${String(value.order_id)}` : '',
  ].filter(Boolean);
  return parts.length > 0 ? parts.join(' · ') : formatRecordValue(refund);
}

function hasItems(value: unknown): boolean {
  return Array.isArray(value) && value.length > 0;
}

function isNamedCall(call: unknown, name: string): boolean {
  return Boolean(call && typeof call === 'object' && 'name' in call && call.name === name);
}

/** True for a failed read. Filing a refund is not a read, so it is skipped. */
function isFailedShopCall(call: unknown): boolean {
  if (!call || typeof call !== 'object' || !('name' in call)) {
    return false;
  }
  if (call.name === 'file_refund_request') {
    return false;
  }
  return !('status' in call) || call.status !== 200;
}
