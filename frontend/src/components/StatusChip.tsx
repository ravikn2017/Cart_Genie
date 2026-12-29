import { Chip } from '@mui/material';
import { statusLabel } from '@/utils/money';

/** A coloured pill for an order or refund status. */
export default function StatusChip({ status }: { status: string }) {
  const color = statusColor(status);
  return <Chip size="small" label={statusLabel(status)} color={color} variant={color === 'default' ? 'outlined' : 'filled'} />;
}

/** Green is done, amber is waiting, blue is refunded, and red is cancelled or rejected. */
function statusColor(status: string): 'default' | 'success' | 'warning' | 'error' | 'info' {
  switch (status) {
    case 'PAID':
    case 'APPROVED':
    case 'AUTO_APPROVED':
      return 'success';
    case 'PENDING_PAYMENT':
    case 'PENDING_APPROVAL':
      return 'warning';
    case 'REFUNDED':
    case 'PARTIALLY_REFUNDED':
      return 'info';
    case 'CANCELLED':
    case 'REJECTED':
      return 'error';
    default:
      return 'default';
  }
}
