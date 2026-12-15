import { useQuery } from '@tanstack/react-query';
import { CircleCheck, CircleX, ClipboardList, Inbox, MessageCircle } from 'lucide-react';
import { queryKeys } from '../../../app/queryKeys';
import { staffProfileApi } from '../../../services/staffProfileApi';
import { InfoTile, ProfileSection } from '../../profile/ProfileTiles';
import { statusLabel } from '../../student/profile/enrollmentFilters';

const MISSING = '-';

function TeacherWork({ work }) {
  return (
    <>
      <ProfileSection title="Hỗ trợ sinh viên" span="full">
        <InfoTile icon={MessageCircle} label="Câu hỏi đã trả lời" value={String(work.questionsAnswered)} />
        <InfoTile icon={Inbox} label="Câu hỏi đang chờ" value={String(work.questionsOpen)} />
      </ProfileSection>
      <section className="student-profile-section student-profile-section--full">
        <h2>Lớp được phân công ({work.classes.length})</h2>
        {work.classes.length === 0 ? (
          <p className="student-profile-empty">Chưa được phân công lớp nào.</p>
        ) : (
          <div className="student-profile-table-wrap">
            <table className="student-profile-table">
              <thead>
                <tr><th>Mã môn</th><th>Tên môn</th><th>Lớp</th><th>Số sinh viên</th><th>Trạng thái</th></tr>
              </thead>
              <tbody>
                {work.classes.map((item) => (
                  <tr key={`${item.courseId}-${item.classId}`}>
                    <td><strong>{item.courseId || MISSING}</strong></td>
                    <td className="student-profile-course-name">{item.courseName || MISSING}</td>
                    <td>{item.className || item.classId || MISSING}</td>
                    <td>{item.studentCount}</td>
                    <td>{statusLabel(item.status) || MISSING}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>
    </>
  );
}

function SeniorWork({ work }) {
  return (
    <ProfileSection title="Công việc kiểm duyệt" span="full">
      <InfoTile icon={ClipboardList} label="Câu trả lời AI đã duyệt" value={String(work.answerReviewsDecided)} />
      <InfoTile icon={ClipboardList} label="Nhiệm vụ đánh giá đã tạo" value={String(work.expertTasksCreated)} />
      <InfoTile icon={CircleCheck} label="Tri thức đã duyệt" value={String(work.knowledgeApproved)} />
      <InfoTile icon={CircleX} label="Tri thức đã từ chối" value={String(work.knowledgeRejected)} />
    </ProfileSection>
  );
}

/** Read-only work of the account: classes of a teacher, review counts of a senior. */
export default function StaffWorkSummary({ userId }) {
  const { data, isError } = useQuery({
    queryKey: queryKeys.staffWorkSummary(userId),
    queryFn: () => staffProfileApi.workSummary(userId),
    enabled: Boolean(userId),
    staleTime: 60_000,
  });
  if (data?.teacher) return <TeacherWork work={data.teacher} />;
  if (data?.senior) return <SeniorWork work={data.senior} />;
  return (
    <section className="student-profile-section student-profile-section--full">
      <h2>Công việc</h2>
      {isError
        ? <p className="student-profile-error" role="alert">Không tải được số liệu công việc. Hãy tải lại trang.</p>
        : <p className="student-profile-empty">Đang tải số liệu công việc...</p>}
    </section>
  );
}
