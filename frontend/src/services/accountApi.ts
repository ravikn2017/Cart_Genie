import { apiClient } from '@/services/httpClient';
import type { Account, LedgerEntry } from '@/types/shop';

export async function fetchMyAccount(): Promise<Account> {
  const response = await apiClient.get<Account>('/api/v1/accounts/me');
  return response.data;
}

export async function fetchMyLedger(): Promise<LedgerEntry[]> {
  const response = await apiClient.get<LedgerEntry[]>('/api/v1/accounts/me/ledger');
  return response.data;
}

export async function addFunds(amountCents: number): Promise<Account> {
  const response = await apiClient.post<Account>('/api/v1/accounts/me/wallet', { amountCents });
  return response.data;
}

export async function listAccounts(): Promise<Account[]> {
  const response = await apiClient.get<Account[]>('/api/v1/accounts');
  return response.data;
}

export async function listLedger(): Promise<LedgerEntry[]> {
  const response = await apiClient.get<LedgerEntry[]>('/api/v1/accounts/ledger');
  return response.data;
}
