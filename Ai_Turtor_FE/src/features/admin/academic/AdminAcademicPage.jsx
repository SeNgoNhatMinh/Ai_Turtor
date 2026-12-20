import AdminAcademic from './AdminAcademicView';
import AdminCourses from '../overview/AdminCourses';
import PageHeader from '../../../components/common/PageHeader';
import { uiCopy } from '../../../constants/uiCopy';

export default function AdminAcademicPage({ section, currentUser, triggerToast }) {
  return (
    <div className="portal-section admin-route-page">
      <PageHeader {...uiCopy.admin.academic} eyebrow="Quản lý học vụ" />
      {section === 'courses' || !section
        ? <AdminCourses />
        : <AdminAcademic section={section} currentUser={currentUser} triggerToast={triggerToast} />}
    </div>
  );
}
