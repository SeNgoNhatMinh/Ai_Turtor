import { Alert } from 'antd';
import { Link } from 'react-router-dom';
import PageHeader from '../../../components/common/PageHeader';
import AiLogFilters from './components/AiLogFilters';
import AiLogMetrics from './components/AiLogMetrics';
import AiRequestLogsTable from './components/AiRequestLogsTable';
import LlmProviderManagementTable from './components/LlmProviderManagementTable';
import { useAdminAiLogs } from './hooks/useAdminAiLogs';
import './AdminAiLogsPage.css';

const SECTIONS = {
  providers: {
    title: 'LLM Provider',
    description: 'Thứ tự ưu tiên, model, trạng thái và số lần gọi của từng provider; bật, tắt hoặc khôi phục provider.',
  },
  history: {
    title: 'Lịch sử câu hỏi & chi phí',
    description: 'Câu hỏi, câu trả lời, token và chi phí của từng yêu cầu. Xem worker chạy ra sao ở trang Truy vết yêu cầu AI.',
  },
};

export default function AdminAiLogsPage({ section = 'providers' }) {
  const controller = useAdminAiLogs(section);
  const page = SECTIONS[section] || SECTIONS.providers;

  return (
    <div className="portal-section admin-route-page admin-ai-logs-page">
      <PageHeader
        eyebrow="Nhật ký trả lời AI"
        title={page.title}
        description={page.description}
      />
      {section === 'history' && <AiLogMetrics summary={controller.summary} />}
      {section === 'history' && (
        <AiLogFilters
          loading={controller.loading}
          onApply={controller.applyFilters}
          onReset={controller.refreshAll}
        />
      )}
      {section === 'history' && (
        <Alert
          className="admin-ai-logs-observability-note"
          type="info"
          showIcon
          message="Cần xem từng bước của một yêu cầu?"
          description={<>Trang <Link to="/admin/ai-traces">Truy vết yêu cầu AI</Link> cho thấy từng worker, thời gian chạy, bước lỗi và output theo trace ID.</>}
        />
      )}
      {section === 'history' && controller.error && (
        <Alert className="admin-ai-logs-alert" type="error" showIcon title={controller.error} />
      )}
      {section === 'providers' && controller.providerError && (
        <Alert
          className="admin-ai-logs-alert"
          type="error"
          showIcon
          closable
          title={controller.providerError}
        />
      )}
      {section === 'providers' && controller.providerNotice && (
        <Alert
          className="admin-ai-logs-alert"
          type="success"
          showIcon
          closable
          title={controller.providerNotice}
        />
      )}
      {section === 'providers' && (
        <LlmProviderManagementTable
          providers={controller.providerConfigs}
          runtimeStats={controller.providerStats}
          runtimeLoading={controller.providerLoading}
          loading={controller.providerConfigLoading}
          mutationKey={controller.providerMutationKey}
          onUpdate={controller.updateProvider}
          onSetEnabled={controller.setProviderEnabled}
          onDelete={controller.deleteProvider}
          onRestore={controller.restoreProvider}
          onReload={controller.reloadProviderChain}
        />
      )}
      {section === 'history' && (
        <AiRequestLogsTable
          logs={controller.logs}
          loading={controller.loading}
          pagination={controller.logPagination}
          query={controller.logQuery}
          onSearch={controller.searchLogs}
          onRefresh={controller.refreshLogs}
          autoRefresh={controller.autoRefresh}
          onAutoRefreshChange={controller.setAutoRefresh}
        />
      )}
    </div>
  );
}
