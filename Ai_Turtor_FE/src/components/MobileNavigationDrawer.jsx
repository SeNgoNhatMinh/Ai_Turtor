import { memo, useMemo, useState } from 'react';
import { Drawer } from 'antd';
import { LogOut, Search, UserRound, X } from 'lucide-react';
import { getNavigationForRole, resolveNavigationSelection } from '../config/navigation';
import { getAccountRoleLabel, normalizeAccountRole } from '../constants/roles';
import { includesSearchText } from '../utils/searchText';
import FptBrand from './common/FptBrand';
import GuideNav from './navigation/GuideNav';
import { getNameInitials } from '../utils/displayNames';
import './MobileNavigationDrawer.css';

function MobileNavigationDrawer({
  open,
  onClose,
  accountRole,
  activeRole,
  activeTab,
  switchTab,
  currentUser,
  studentCode = '',
  courseId,
  classId,
  onLogout,
  onOpenProfile,
}) {
  const [searchQuery, setSearchQuery] = useState('');
  const normalizedRole = normalizeAccountRole(accountRole || activeRole);
  const roleLabel = getAccountRoleLabel(normalizedRole);
  const navigation = useMemo(() => getNavigationForRole(normalizedRole), [normalizedRole]);
  const avatarText = getNameInitials(currentUser?.fullName || roleLabel, 'AI');
  const selectedKey = resolveNavigationSelection(activeTab);
  const items = useMemo(() => navigation.flatMap((item) => {
    const children = (item.children || []).filter((child) => (
      includesSearchText(`${item.label} ${child.label} ${child.description}`, searchQuery)
    ));
    const selfMatch = includesSearchText(`${item.label} ${item.description}`, searchQuery);
    if (searchQuery && !selfMatch && children.length === 0) return [];
    return [{
      ...item,
      children: item.children ? (searchQuery && !selfMatch ? children : item.children) : undefined,
    }];
  }), [navigation, searchQuery]);

  const navigate = (key) => {
    switchTab(key);
    onClose();
  };

  return (
    <Drawer
      className="mobile-navigation-drawer"
      rootClassName={`mobile-navigation-drawer-root role-${activeRole}`}
      placement="left"
      size={360}
      open={open}
      onClose={onClose}
      title={<FptBrand compact />}
      aria-label="Điều hướng chính"
    >
      <div className="mobile-navigation-drawer__profile">
        <div className="mobile-navigation-drawer__avatar" aria-hidden="true">
          {avatarText}
        </div>
        <div>
          <strong>{currentUser?.fullName || roleLabel}</strong>
          <span>{roleLabel}</span>
          {studentCode && <span>MSSV: {studentCode}</span>}
        </div>
      </div>

      {activeRole === 'student' && (
        <div className="mobile-navigation-drawer__context">
          <span>Môn học hiện tại</span>
          <strong>{courseId || 'Chưa chọn môn'}</strong>
          <small>{classId ? `Lớp ${classId}` : 'Chưa chọn lớp'}</small>
        </div>
      )}

      <label className="mobile-navigation-drawer__search">
        <Search size={19} aria-hidden="true" />
        <input
          type="search"
          value={searchQuery}
          onChange={(event) => setSearchQuery(event.target.value)}
          placeholder="Tìm chức năng"
          aria-label="Tìm chức năng trong menu"
        />
        {searchQuery && (
          <button type="button" onClick={() => setSearchQuery('')} aria-label="Xóa nội dung tìm kiếm">
            <X size={18} aria-hidden="true" />
          </button>
        )}
      </label>

      <div className="mobile-navigation-drawer__menu">
        {items.length ? (
          <GuideNav
            navigation={items}
            selectedKey={selectedKey}
            onNavigate={navigate}
            expandAll={Boolean(searchQuery)}
            idPrefix="drawer-guide"
            label={`Menu ${roleLabel}`}
          />
        ) : (
          <p className="mobile-navigation-drawer__empty">Không tìm thấy chức năng phù hợp.</p>
        )}
      </div>

      <div className="mobile-navigation-drawer__footer">
        <button type="button" onClick={onOpenProfile} disabled={!currentUser}>
          <UserRound size={20} aria-hidden="true" />
          <span>Hồ sơ & bảo mật</span>
        </button>
        <button type="button" className="is-danger" onClick={onLogout}>
          <LogOut size={20} aria-hidden="true" />
          <span>Đăng xuất</span>
        </button>
      </div>
    </Drawer>
  );
}

export default memo(MobileNavigationDrawer);
