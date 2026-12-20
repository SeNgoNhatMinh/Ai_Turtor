import ProfileEditModal from '../../profile/ProfileEditModal';
import { STAFF_PROFILE_SECTIONS } from './staffProfileFields';
import { useStaffProfileDetails } from './useStaffProfileDetails';

// The owner edits only their own fields; an admin edits every field.
export default function StaffProfileEditModal({ isOpen, onClose, userId, isAdmin = false }) {
  const detailsState = useStaffProfileDetails(userId);
  return (
    <ProfileEditModal
      isOpen={isOpen}
      onClose={onClose}
      userId={userId}
      isAdmin={isAdmin}
      title={isAdmin ? 'Hồ sơ GV và Senior (quản trị)' : 'Cập nhật hồ sơ'}
      note="Họ tên, học vị, chức vụ và thông tin công tác do quản trị viên cập nhật."
      profileSections={STAFF_PROFILE_SECTIONS}
      ownerEdit="staff"
      codeLabel="Mã cán bộ"
      code={detailsState.details?.staffCode}
      detailsState={detailsState}
    />
  );
}
