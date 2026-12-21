import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import {
  Alert, Button, Card, Space, Switch, Table, Tag, Upload, message,
} from 'antd';
import {
  ArrowLeft, Download, FileCheck2, FileSpreadsheet, UserPlus,
} from 'lucide-react';
import { useNavigate } from 'react-router-dom';
import PageHeader from '../../../components/common/PageHeader';
import { confirmAction } from '../../../components/common/confirmDialog';
import { getUserFacingError } from '../../../services/apiClient';
import { saveBlob, studentAccountImportApi } from '../../../services/adminManagementApi';
import { downloadCsv } from '../../learning-statistics/statisticsFormat';
import './AdminManagement.css';

const MAX_BYTES = 2 * 1024 * 1024;

function rowColumns() {
  return [
    { title: 'Dòng', dataIndex: 'rowNumber', width: 70 },
    { title: 'Họ và tên', dataIndex: 'fullName', render: (value) => value || '-' },
    { title: 'Email', dataIndex: 'email', render: (value) => value || '-' },
    { title: 'MSSV', dataIndex: 'studentCode', width: 110, render: (value) => value || <span className="admin-mgmt__muted">Tự cấp</span> },
    {
      title: 'Kết quả', key: 'status', width: 300,
      render: (_, row) => (row.status === 'VALID'
        ? <Tag color="green">Hợp lệ</Tag>
        : (
          <ul className="admin-mgmt__errors">
            {row.errors.map((error) => <li key={error}><Tag color="red">Lỗi</Tag>{error}</li>)}
          </ul>
        )),
    },
  ];
}

/** "Tạo tài khoản sinh viên từ Excel": download the template, check the sheet, create the valid rows. */
export default function StudentAccountImportPage() {
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const [file, setFile] = useState(null);
  const [preview, setPreview] = useState(null);
  const [result, setResult] = useState(null);
  const [busy, setBusy] = useState('');
  const [onlyErrors, setOnlyErrors] = useState(false);
  const [showPasswords, setShowPasswords] = useState(false);

  const reset = (nextFile) => {
    setFile(nextFile);
    setPreview(null);
    setResult(null);
    setOnlyErrors(false);
  };

  const downloadTemplate = async () => {
    setBusy('template');
    try {
      saveBlob(await studentAccountImportApi.template(), 'mau-tao-tai-khoan-sinh-vien.xlsx');
    } catch (error) {
      message.error(getUserFacingError(error, 'Không tải được tệp mẫu.'));
    } finally {
      setBusy('');
    }
  };

  const check = async () => {
    setBusy('preview');
    try {
      setPreview(await studentAccountImportApi.preview(file));
    } catch (error) {
      setPreview(null);
      message.error(getUserFacingError(error, 'Không kiểm tra được tệp.'));
    } finally {
      setBusy('');
    }
  };

  const create = () => confirmAction({
    title: `Tạo ${preview.validCount} tài khoản sinh viên?`,
    content: preview.errorCount
      ? `${preview.errorCount} dòng lỗi sẽ được bỏ qua. Mật khẩu tạm chỉ hiện một lần ngay sau khi tạo.`
      : 'Mật khẩu tạm chỉ hiện một lần ngay sau khi tạo.',
    okText: 'Tạo tài khoản',
    onOk: async () => {
      setBusy('create');
      try {
        const created = await studentAccountImportApi.create(file);
        setResult(created);
        setPreview(null);
        message.success(`Đã tạo ${created.createdCount} tài khoản sinh viên.`);
        await queryClient.invalidateQueries({ queryKey: ['admin', 'users'] });
      } catch (error) {
        message.error(getUserFacingError(error, 'Không tạo được tài khoản.'));
      } finally {
        setBusy('');
      }
    },
  });

  const downloadPasswords = () => downloadCsv('tai-khoan-sinh-vien-moi.csv', [
    { title: 'MSSV', value: (row) => row.studentCode },
    { title: 'Họ và tên', value: (row) => row.fullName },
    { title: 'Email', value: (row) => row.email },
    { title: 'Mật khẩu tạm', value: (row) => row.temporaryPassword },
  ], result.created);

  const previewRows = preview ? preview.rows.filter((row) => !onlyErrors || row.status === 'ERROR') : [];

  return (
    <div className="portal-section admin-route-page admin-mgmt">
      <PageHeader
        eyebrow="Hệ thống"
        title="Tạo tài khoản sinh viên từ Excel"
        description="Mỗi dòng là một sinh viên. Hệ thống kiểm tra trước, chỉ tạo các dòng hợp lệ và cấp mật khẩu tạm."
        actions={<Button icon={<ArrowLeft size={14} />} onClick={() => navigate('/admin/accounts?tab=students')}>Về danh sách tài khoản</Button>}
      />

      <Card size="small" title="1. Chuẩn bị tệp">
        <Space orientation="vertical" style={{ width: '100%' }}>
          <p className="admin-mgmt__note">
            Cột bắt buộc: Họ và tên, Email. Cột không bắt buộc: MSSV (SE + 6 chữ số, để trống thì hệ thống tự cấp), Số điện thoại.
            Tối đa 1000 sinh viên, tệp .xlsx dưới 2 MB.
          </p>
          <Button icon={<Download size={14} />} loading={busy === 'template'} onClick={downloadTemplate}>Tải tệp mẫu</Button>
        </Space>
      </Card>

      <Card size="small" title="2. Chọn tệp và kiểm tra">
        <Space orientation="vertical" style={{ width: '100%' }}>
          <Upload.Dragger
            accept=".xlsx"
            maxCount={1}
            fileList={file ? [{ uid: 'file', name: file.name, status: 'done' }] : []}
            beforeUpload={(next) => {
              if (!next.name.toLowerCase().endsWith('.xlsx')) {
                message.error('Chỉ nhận tệp .xlsx.');
              } else if (next.size > MAX_BYTES) {
                message.error('Tệp lớn hơn 2 MB.');
              } else {
                reset(next);
              }
              return false;
            }}
            onRemove={() => reset(null)}
          >
            <p><FileSpreadsheet size={28} aria-hidden="true" /></p>
            <p>Kéo tệp vào đây hoặc bấm để chọn tệp .xlsx</p>
          </Upload.Dragger>
          <Button type="primary" icon={<FileCheck2 size={14} />} disabled={!file} loading={busy === 'preview'} onClick={check}>
            Kiểm tra tệp
          </Button>
        </Space>
      </Card>

      {preview && (
        <Card
          size="small"
          title="3. Kết quả kiểm tra"
          extra={(
            <Button
              type="primary"
              icon={<UserPlus size={14} />}
              disabled={!preview.validCount}
              loading={busy === 'create'}
              onClick={create}
            >
              Tạo {preview.validCount} tài khoản
            </Button>
          )}
        >
          <div className="admin-mgmt__summary" style={{ marginBottom: 12 }}>
            <span>Tổng <strong>{preview.totalRows}</strong> dòng</span>
            <Tag color="green">{preview.validCount} hợp lệ</Tag>
            <Tag color={preview.errorCount ? 'red' : 'default'}>{preview.errorCount} lỗi</Tag>
            {preview.errorCount > 0 && (
              <Space>
                <Switch checked={onlyErrors} onChange={setOnlyErrors} aria-label="Chỉ xem dòng lỗi" />
                <span>Chỉ xem dòng lỗi</span>
              </Space>
            )}
          </div>
          {preview.errorCount > 0 && (
            <Alert
              type="warning"
              showIcon
              style={{ marginBottom: 12 }}
              title="Có dòng lỗi"
              description="Sửa tệp rồi chọn lại để kiểm tra, hoặc tạo ngay các dòng hợp lệ (dòng lỗi được bỏ qua)."
            />
          )}
          <Table
            size="small"
            rowKey="rowNumber"
            dataSource={previewRows}
            columns={rowColumns()}
            pagination={previewRows.length > 20 ? { pageSize: 20, showSizeChanger: false } : false}
          />
        </Card>
      )}

      {result && (
        <Card size="small" title="Đã tạo tài khoản">
          <Alert
            type="success"
            showIcon
            style={{ marginBottom: 12 }}
            title={`Đã tạo ${result.createdCount} tài khoản${result.skippedCount ? `, bỏ qua ${result.skippedCount} dòng lỗi` : ''}.`}
            description="Mật khẩu tạm chỉ hiện ở đây một lần. Hãy tải danh sách và gửi cho từng sinh viên; sinh viên nên đổi mật khẩu sau khi đăng nhập."
          />
          <div className="admin-mgmt__toolbar" style={{ marginBottom: 12 }}>
            <Button type="primary" icon={<Download size={14} />} disabled={!result.createdCount} onClick={downloadPasswords}>
              Tải danh sách mật khẩu (CSV)
            </Button>
            <Space>
              <Switch checked={showPasswords} onChange={setShowPasswords} aria-label="Hiện mật khẩu tạm" />
              <span>Hiện mật khẩu tạm</span>
            </Space>
          </div>
          <Table
            size="small"
            rowKey="userId"
            dataSource={result.created}
            pagination={result.created.length > 20 ? { pageSize: 20, showSizeChanger: false } : false}
            columns={[
              { title: 'Dòng', dataIndex: 'rowNumber', width: 70 },
              { title: 'MSSV', dataIndex: 'studentCode', width: 110 },
              { title: 'Họ và tên', dataIndex: 'fullName' },
              { title: 'Email', dataIndex: 'email' },
              {
                title: 'Mật khẩu tạm', dataIndex: 'temporaryPassword', width: 150,
                render: (value) => <code>{showPasswords ? value : '••••••••••'}</code>,
              },
            ]}
          />
          {result.skippedCount > 0 && (
            <Table
              size="small"
              style={{ marginTop: 12 }}
              title={() => `Dòng bị bỏ qua (${result.skippedCount})`}
              rowKey="rowNumber"
              dataSource={result.skipped}
              columns={rowColumns()}
              pagination={false}
            />
          )}
        </Card>
      )}
    </div>
  );
}
