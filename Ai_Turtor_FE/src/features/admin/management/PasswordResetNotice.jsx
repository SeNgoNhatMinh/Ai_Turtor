import { useQuery } from '@tanstack/react-query';
import { Alert, Button } from 'antd';
import { passwordResetRequestsApi } from '../../../services/adminManagementApi';
import { PASSWORD_RESET_PENDING_KEY } from './managementQueries';

/** Tells the admin on the dashboard that people are waiting for a password reset; nothing when nobody is. */
export default function PasswordResetNotice({ onNavigate }) {
  const { data: pending = 0 } = useQuery({
    queryKey: PASSWORD_RESET_PENDING_KEY,
    queryFn: ({ signal }) => passwordResetRequestsApi.pendingCount({ signal }),
    refetchInterval: 60_000,
  });
  if (!pending) return null;
  return (
    <Alert
      type="warning"
      showIcon
      title={`${pending} yêu cầu quên mật khẩu đang chờ xử lý.`}
      action={(
        <Button size="small" onClick={() => onNavigate?.('/admin/password-reset-requests')}>
          Xem yêu cầu
        </Button>
      )}
    />
  );
}
