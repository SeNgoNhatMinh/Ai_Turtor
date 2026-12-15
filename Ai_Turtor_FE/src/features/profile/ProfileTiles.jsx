/** Labelled tiles and sections shared by the student and the staff profile page. */
import '../student/profile/StudentProfilePage.css';

const MISSING = '-';

export function InfoTile({ icon: Icon, label, value }) {
  return (
    <div className="student-profile-tile">
      <Icon size={17} aria-hidden="true" />
      <div>
        <span>{label}</span>
        <strong>{value || MISSING}</strong>
      </div>
    </div>
  );
}

export function ProfileSection({ title, span, columns = 2, children }) {
  return (
    <section className={`student-profile-section student-profile-section--${span}`}>
      <h2>{title}</h2>
      <div className={`student-profile-tiles student-profile-tiles--${columns}`}>{children}</div>
    </section>
  );
}
