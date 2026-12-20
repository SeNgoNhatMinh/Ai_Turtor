import { Alert, Descriptions, Skeleton } from 'antd';
import { useProfile } from '../../../hooks/useProfile';
import { getUserFacingError } from '../../../services/apiClient';
import { STAFF_PROFILE_SECTIONS } from '../../staff/profile/staffProfileFields';
import { useStaffProfileDetails } from '../../staff/profile/useStaffProfileDetails';
import { STUDENT_PROFILE_SECTIONS } from '../../student/profile/studentProfileFields';
import { formatValue, splitVietnameseName } from '../../student/profile/studentProfileFormat';
import { useStudentProfileDetails } from '../../student/profile/useStudentProfileDetails';

function Sections({ sections, info, error, isLoading, ready, errorText }) {
  if (error) return <Alert type="error" showIcon title={getUserFacingError(error, errorText)} />;
  if (isLoading || !ready) return <Skeleton active paragraph={{ rows: 6 }} />;
  return sections.map((section) => (
    <Descriptions
      key={section.title}
      title={section.title}
      bordered
      size="small"
      column={{ xs: 1, md: 2 }}
      style={{ marginBottom: 20 }}
      items={section.fields.map((field) => ({
        key: field.key,
        label: field.label,
        children: formatValue(info[field.key], field.input) || '-',
      }))}
    />
  ));
}

/** Every stored field of a student profile, grouped like the student's own page. `row` = list row. */
export function StudentProfileSections({ row }) {
  const { profile, error: profileError } = useProfile(row.userId);
  const { details, error: detailsError, isLoading } = useStudentProfileDetails(row.userId);
  const info = { ...row, ...profile, ...details, studentCode: details?.studentCode || row.studentCode };
  Object.assign(info, splitVietnameseName(info.fullName));
  // Classes come from enrollments, shown in the course table instead.
  const sections = STUDENT_PROFILE_SECTIONS.map((section) => ({
    ...section,
    fields: section.fields.filter((field) => field.key !== 'classNames'),
  }));
  return (
    <Sections
      sections={sections}
      info={info}
      error={profileError || detailsError}
      isLoading={isLoading}
      ready={Boolean(profile && details)}
      errorText="Không tải được hồ sơ sinh viên."
    />
  );
}

/** Every stored field of a teacher or Senior Mentor profile. `row` = list row. */
export function StaffProfileSections({ row }) {
  const { profile, error: profileError } = useProfile(row.userId);
  const { details, error: detailsError, isLoading } = useStaffProfileDetails(row.userId);
  return (
    <Sections
      sections={STAFF_PROFILE_SECTIONS}
      info={{ ...row, ...profile, ...details }}
      error={profileError || detailsError}
      isLoading={isLoading}
      ready={Boolean(profile && details)}
      errorText="Không tải được hồ sơ."
    />
  );
}
