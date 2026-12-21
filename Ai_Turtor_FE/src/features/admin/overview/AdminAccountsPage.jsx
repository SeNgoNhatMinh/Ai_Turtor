import { Button } from 'antd';
import { FileSpreadsheet } from 'lucide-react';
import { useNavigate, useSearchParams } from 'react-router-dom';
import PageHeader from '../../../components/common/PageHeader';
import AdminOverview from './AdminOverview';
import { ADMIN_OVERVIEW_TABS } from './overviewTabs';

/** "Tài khoản": every account, one tab per role; ?tab= picks the tab (used by the dashboard links). */
export default function AdminAccountsPage({ currentUser }) {
  const [params, setParams] = useSearchParams();
  const navigate = useNavigate();
  const requested = params.get('tab');
  const tab = ADMIN_OVERVIEW_TABS.includes(requested) ? requested : ADMIN_OVERVIEW_TABS[0];
  return (
    <div className="portal-section admin-route-page">
      <PageHeader
        eyebrow="Hệ thống"
        title="Tài khoản"
        description="Sinh viên, giảng viên, Senior Mentor và quản trị viên. Bấm vào một dòng để xem chi tiết và chỉnh sửa."
        actions={(
          <Button icon={<FileSpreadsheet size={14} />} onClick={() => navigate('/admin/accounts/import')}>
            Thêm sinh viên từ Excel
          </Button>
        )}
      />
      <AdminOverview
        tab={tab}
        onTabChange={(next) => setParams({ tab: next }, { replace: true })}
        selfId={currentUser?.userId || currentUser?.id || ''}
      />
    </div>
  );
}
