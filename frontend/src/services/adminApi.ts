import { apiClient } from '@/services/httpClient';
import type { Role, User } from '@/types/auth';
import type { AgentTurn, AgentTurnSummary, AuditLog } from '@/types/shop';

export async function listUsers(): Promise<User[]> {
  const response = await apiClient.get<User[]>('/api/v1/users');
  return response.data;
}

export async function changeUserRole(id: string, role: Role): Promise<User> {
  const response = await apiClient.patch<User>(`/api/v1/users/${id}/role`, { role });
  return response.data;
}

export async function listAuditLogs(): Promise<AuditLog[]> {
  const response = await apiClient.get<AuditLog[]>('/api/v1/audit-logs');
  return response.data;
}

export async function listAgentTurns(): Promise<AgentTurnSummary[]> {
  const response = await apiClient.get<AgentTurnSummary[]>('/api/v1/agent-turns');
  return response.data;
}

export async function getAgentTurn(turnId: string): Promise<AgentTurn> {
  const response = await apiClient.get<AgentTurn>(`/api/v1/agent-turns/${turnId}`);
  return response.data;
}
