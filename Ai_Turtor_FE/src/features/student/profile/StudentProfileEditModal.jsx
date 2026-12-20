import ProfileEditModal from '../../profile/ProfileEditModal';
import { STUDENT_PROFILE_SECTIONS } from './studentProfileFields';
import { useStudentProfileDetails } from './useStudentProfileDetails';

// The student edits only their personal fields; an admin edits every field.
export default function StudentProfileEditModal({ isOpen, onClose, userId, isAdmin = false }) {
  const detailsState = useStudentProfileDetails(userId);
  return (
    <ProfileEditModal
      isOpen={isOpen}
      onClose={onClose}
      userId={userId}
      isAdmin={isAdmin}
      title={isAdmin ? 'Hồ sơ sinh viên (quản trị)' : 'Cập nhật hồ sơ sinh viên'}
      note="Họ tên, thông tin học thuật và các thông tin khác do quản trị viên cập nhật."
      profileSections={STUDENT_PROFILE_SECTIONS}
      ownerEdit="student"
      codeLabel="MSSV"
      code={detailsState.details?.studentCode}
      detailsState={detailsState}
      editIdentity
    />
  );
}
