/** API calls for wallets and the ledger. All amounts are whole cents. */

import { apiClient } from '@/services/httpClient';
import type { Account, LedgerEntry } from '@/types/shop';

/** Returns the signed-in user's account and balance. */
export async function fetchMyAccount(): Promise<Account> {
  const response = await apiClient.get<Account>('/api/v1/accounts/me');
  return response.data;
}

/** Returns the transfers in and out of the signed-in user's account. */
export async function fetchMyLedger(): Promise<LedgerEntry[]> {
  const response = await apiClient.get<LedgerEntry[]>('/api/v1/accounts/me/ledger');
  return response.data;
}

/** Adds practice money to the signed-in user's account and returns the new balance. */
export async function addFunds(amountCents: number): Promise<Account> {
  const response = await apiClient.post<Account>('/api/v1/accounts/me/wallet', { amountCents });
  return response.data;
}

/** Returns every platform and customer account. Admin only. */
export async function listAccounts(): Promise<Account[]> {
  const response = await apiClient.get<Account[]>('/api/v1/accounts');
  return response.data;
}

/** Returns every transfer in the shop. Admin only. */
export async function listLedger(): Promise<LedgerEntry[]> {
  const response = await apiClient.get<LedgerEntry[]>('/api/v1/accounts/ledger');
  return response.data;
}
