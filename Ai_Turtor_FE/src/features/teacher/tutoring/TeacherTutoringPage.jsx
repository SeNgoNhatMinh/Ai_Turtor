import { useEffect, useMemo, useState } from "react";
import { useQueries, useQuery } from "@tanstack/react-query";
import { useLocation, useSearchParams } from "react-router-dom";
import { Button, Card, Drawer, Empty, Input, Select, Skeleton, Tag } from "antd";
import { ArrowRight, GraduationCap, Lightbulb, MessageSquareText, Search, TriangleAlert, Users } from "lucide-react";
import { queryKeys } from "../../../app/queryKeys";
import PageHeader from "../../../components/common/PageHeader";
import { CollectionPagination } from "../../../components/common/CollectionControls";
import { getUserFacingError } from "../../../services/apiClient";
import { asArray } from "../../../services/normalizers";
import { teacherApi } from "../../../services/teacherApi";
import { tutorSessionApi } from "../../../services/tutorSessionApi";
import { getPersonEmail } from "../../../utils/displayNames";
import {
  buildClassStudentRows,
  classScopeKey,
  formatTeacherStudentLabel,
  formatTutorWhen,
  groupRowsByClass,
  mergeRosterIdentity,
  sessionHeadline,
  sessionStatusLabel,
  studentInitials,
  supportLevelLabel,
  uniqueClassScopes,
} from "./teacherTutoringStudents";
import TeacherTranscriptThread from "./TeacherTranscriptThread";
import StudentTeachingRagPanel from "../behaviors/StudentTeachingRagPanel";
import "./TeacherTutoringPage.css";

const EMPTY_LIST = [];

// First page of the recent-chat drawer. "Hiển thị thêm" reveals the next page.
const RECENT_CHAT_LIMIT = 5;

/** When the chat really happened: its last message, not updatedAt (moved by summary runs). */
function chatWhen(item) {
  return item?.lastMessageAt || item?.createdAt || item?.sharedWithTeacherAt || item?.startedAt || item?.updatedAt;
}

function chatTimestamp(item) {
  const value = chatWhen(item);
  const date = Array.isArray(value)
    ? new Date(value[0], (value[1] || 1) - 1, value[2] || 1, value[3] || 0, value[4] || 0, value[5] || 0)
    : new Date(value || 0);
  return Number.isNaN(date.getTime()) ? 0 : date.getTime();
}

/** Sessions + teacher summaries, newest first — the "đoạn chat" list on the student card. */
function collectRecentChats(student) {
  const sessions = (student?.sessions || []).map((session) => ({
    ...session,
    _chatKind: "session",
    _chatAt: chatTimestamp(session),
  }));
  const summaries = (student?.summaries || []).map((summary) => ({
    ...summary,
    _chatKind: "summary",
    _chatAt: chatTimestamp(summary),
  }));
  return [...sessions, ...summaries].sort((left, right) => right._chatAt - left._chatAt);
}

const STUDENT_PAGE_SIZE_OPTIONS = [12, 24, 48];
const LINK_PARAMS = ["focus", "courseId", "classId", "studentId", "reviewId"];

/**
 * A notification links one student's support panel:
 * /teacher/ai-tutoring?focus=support&courseId=…&classId=…&studentId=…
 */
function readTutoringLink(params) {
  const courseId = String(params.get("courseId") || "").trim();
  const classId = String(params.get("classId") || "").trim();
  if (!courseId || !classId) return null;
  return {
    courseId,
    classId,
    key: classScopeKey(courseId, classId),
    studentId: String(params.get("studentId") || "").trim(),
    focus: params.get("focus") === "chats" ? "chats" : "support",
  };
}

/** Card tone and status tag, matching the Senior review tiles. */
function studentTileStatus(student) {
  const weakCount = student?.weakTopics?.length || 0;
  if (weakCount > 0) {
    return { tone: "attention", tag: { label: `Cần củng cố · ${weakCount} chủ đề`, color: "gold" } };
  }
  if (student?.hasActivity) {
    return { tone: "active", tag: { label: "Đã học với AI Tutor", color: "blue" } };
  }
  return { tone: "idle", tag: { label: "Chưa học" } };
}

function studentDisplayName(student) {
  return student?.studentName || student?.fullName || formatTeacherStudentLabel(student, "Sinh viên");
}

function supportNeedScore(student) {
  return (student?.weakTopics?.length || 0) * 10 + (student?.hasActivity ? 1 : 0);
}

// Deterministic accent colour per course so class cards are easy to scan.
const CLASS_ACCENTS = ["#2563eb", "#ea580c", "#059669", "#7c3aed", "#0891b2", "#db2777"];
function classAccent(courseId) {
  const text = String(courseId || "");
  let hash = 0;
  for (let index = 0; index < text.length; index += 1) {
    hash = (hash * 31 + text.charCodeAt(index)) % 997;
  }
  return CLASS_ACCENTS[hash % CLASS_ACCENTS.length];
}

const formatCount = (value) => (Number(value) || 0).toLocaleString("vi-VN");

const settledValue = (results, index, fallback) =>
  results[index]?.status === "fulfilled" ? results[index].value : fallback;

async function loadClassBundle(teacherId, scope, signal, page = 0, size = 50, query = "") {
  const results = await Promise.allSettled([
    tutorSessionApi.listTeacherSummaries(teacherId, scope.courseId, scope.classId, { signal }),
    tutorSessionApi.listTeacherSessions(teacherId, scope.courseId, scope.classId, { signal }),
    teacherApi.getClassStudents(scope.courseId, scope.classId, teacherId, { signal, page, size, query }),
    teacherApi.getCourseMemories(scope.courseId, scope.classId, { signal }),
  ]);
  if (signal.aborted) throw new DOMException("Aborted", "AbortError");
  if (results.every((result) => result.status === "rejected")) {
    throw results[0].reason || new Error("Không thể tải dữ liệu lớp.");
  }
  const rosterResponse = settledValue(results, 2, {});
  const roster = asArray(rosterResponse, "students", "items", "content");
  return {
    rosterMeta: {
      totalElements: Number(rosterResponse?.totalElements ?? rosterResponse?.count ?? roster.length),
      totalPages: Number(rosterResponse?.totalPages ?? 1),
      page: Number(rosterResponse?.page ?? page),
      size: Number(rosterResponse?.size ?? size),
    },
    students: buildClassStudentRows({
      roster,
      memories: asArray(settledValue(results, 3, {}), "memories", "items", "content"),
      sessions: asArray(settledValue(results, 1, {}), "sessions", "items", "content").map((item) =>
        mergeRosterIdentity(item, roster),
      ),
      summaries: asArray(settledValue(results, 0, {}), "summaries", "items", "content").map((item) =>
        mergeRosterIdentity(item, roster),
      ),
      courseId: scope.courseId,
      classId: scope.classId,
      classLabel: scope.label,
    }),
  };
}

export default function TeacherTutoringPage({ teacherId, setCourseId, setClassId, triggerToast }) {
  const [activeClassKey, setActiveClassKey] = useState("");
  const [studentPage, setStudentPage] = useState(0);
  const [studentPageSize, setStudentPageSize] = useState(STUDENT_PAGE_SIZE_OPTIONS[1]);
  const [selectedStudent, setSelectedStudent] = useState(null);
  const [selectedSummary, setSelectedSummary] = useState(null);
  const [drawerFocus, setDrawerFocus] = useState("support");
  const [visibleChatCount, setVisibleChatCount] = useState(RECENT_CHAT_LIMIT);
  const [query, setQuery] = useState("");
  const [debouncedQuery, setDebouncedQuery] = useState("");
  const [classQuery, setClassQuery] = useState("");
  const location = useLocation();
  const [searchParams, setSearchParams] = useSearchParams();
  const link = useMemo(() => readTutoringLink(searchParams), [searchParams]);
  // Each notification click is a new navigation (location.key), even to the same link.
  const [linkClassApplied, setLinkClassApplied] = useState("");
  const [linkStudentApplied, setLinkStudentApplied] = useState("");

  const classesQuery = useQuery({
    queryKey: queryKeys.teacherClasses(teacherId),
    queryFn: async ({ signal }) =>
      asArray(await teacherApi.getClassSections(teacherId, { signal }), "classes", "classSections", "content"),
    enabled: Boolean(teacherId),
    staleTime: 60_000,
  });
  const classScopes = useMemo(() => uniqueClassScopes(classesQuery.data || EMPTY_LIST), [classesQuery.data]);
  const effectiveActiveClassKey = useMemo(() => {
    if (classScopes.some((scope) => scope.key === activeClassKey)) return activeClassKey;
    return "";
  }, [activeClassKey, classScopes]);
  const activeScope = classScopes.find((scope) => scope.key === effectiveActiveClassKey);
  const scopeKeys = useMemo(
    () => (activeScope ? [activeScope.key, studentPage, studentPageSize, debouncedQuery] : []),
    [activeScope, debouncedQuery, studentPage, studentPageSize],
  );
  const tutoringQueryKey = queryKeys.teacherTutoringBundle(teacherId, scopeKeys);
  const tutoringQuery = useQuery({
    queryKey: tutoringQueryKey,
    queryFn: async ({ signal }) => {
      return loadClassBundle(teacherId, activeScope, signal, studentPage, studentPageSize, debouncedQuery);
    },
    enabled: Boolean(teacherId && activeScope),
    staleTime: 30_000,
  });
  const studentRows = tutoringQuery.data?.students || EMPTY_LIST;
  // Server-side roster paging, shaped for the shared CollectionPagination bar.
  const rosterMeta = tutoringQuery.data?.rosterMeta;
  const rosterTotal = Number(rosterMeta?.totalElements ?? studentRows.length) || 0;
  const rosterPageCount = Math.max(1, Number(rosterMeta?.totalPages) || 1);
  const rosterPagination = {
    pageIndex: studentPage,
    pageCount: rosterPageCount,
    pageSize: studentPageSize,
    pageSizeOptions: STUDENT_PAGE_SIZE_OPTIONS,
    filteredCount: rosterTotal,
    rangeStart: rosterTotal === 0 ? 0 : studentPage * studentPageSize + 1,
    rangeEnd: Math.min(rosterTotal, studentPage * studentPageSize + studentRows.length),
    setPageIndex: (next) => {
      const page = Number(next);
      if (Number.isFinite(page)) setStudentPage(Math.min(Math.max(0, page), rosterPageCount - 1));
    },
    setPageSize: (next) => {
      setStudentPageSize(Number(next) || STUDENT_PAGE_SIZE_OPTIONS[1]);
      setStudentPage(0);
    },
  };

  // "Tất cả lớp" overview: teachers first see the classes they teach and
  // only open one class to reveal its students. The overview therefore
  // loads just a lightweight student count per class, never the rosters.
  const overviewQueries = useQueries({
    queries: classScopes.map((scope) => ({
      queryKey: ["teacher", "tutoring", "class-student-count", teacherId, scope.key],
      queryFn: async ({ signal }) =>
        teacherApi.getClassStudents(scope.courseId, scope.classId, teacherId, { signal, page: 0, size: 1 }),
      enabled: Boolean(teacherId && !activeScope),
      staleTime: 60_000,
    })),
  });
  const overviewBundles = classScopes.map((scope, index) => ({
    scope,
    query: overviewQueries[index],
    total: Number(
      overviewQueries[index]?.data?.totalElements ?? overviewQueries[index]?.data?.count ?? 0,
    ),
  }));
  const overviewTotalStudents = overviewBundles.reduce((sum, item) => sum + item.total, 0);
  // overviewBundles is rebuilt every render, so memoising this filter never hit.
  const classKeyword = classQuery.trim().toLowerCase();
  const filteredOverviewBundles = classKeyword
    ? overviewBundles.filter(({ scope }) =>
      [scope.courseId, scope.classId, scope.className, scope.label]
        .filter(Boolean)
        .some((value) => String(value).toLowerCase().includes(classKeyword)))
    : overviewBundles;
  // Only a first load (no data yet) shows the loading state. Background refetches
  // (window focus, realtime, stale data) keep the current list on screen, so the
  // page — and the blurred backdrop behind an open drawer — does not flash.
  const overviewLoading = Boolean(teacherId && !activeScope
    && overviewQueries.some((query) => query?.isPending));
  const loading =
    Boolean(teacherId) &&
    (classesQuery.isPending ||
      (Boolean(activeScope) && tutoringQuery.isPending));

  useEffect(() => {
    const timer = window.setTimeout(() => {
      setDebouncedQuery(query.trim());
      setStudentPage(0);
    }, 250);
    return () => window.clearTimeout(timer);
  }, [query]);

  useEffect(() => {
    const error = classesQuery.error || tutoringQuery.error;
    if (!error) return;
    triggerToast?.(getUserFacingError(error, "Không thể tải dữ liệu gia sư của lớp."), 'error');
  }, [classesQuery.error, triggerToast, tutoringQuery.error]);

  const transcriptKind = selectedSummary?._transcriptKind || "";
  const transcriptId = selectedSummary?.id || "";
  const transcriptQuery = useQuery({
    queryKey: queryKeys.teacherTutorTranscript(teacherId, transcriptKind, transcriptId),
    queryFn: async ({ signal }) => {
      const data =
        transcriptKind === "session"
          ? await tutorSessionApi.getSessionTranscript(teacherId, transcriptId, { signal })
          : await tutorSessionApi.getTranscript(teacherId, transcriptId, { signal });
      return asArray(data, "messages", "content", "items");
    },
    enabled: Boolean(teacherId && transcriptKind && transcriptId),
    staleTime: 60_000,
  });
  const transcript = transcriptQuery.data || EMPTY_LIST;

  useEffect(() => {
    if (!transcriptQuery.error) return;
    triggerToast?.(getUserFacingError(transcriptQuery.error, "Không thể tải toàn bộ hội thoại."), 'error');
  }, [transcriptQuery.error, triggerToast]);

  const scopedRows = useMemo(
    () => [...studentRows].sort((left, right) => {
      const byNeed = supportNeedScore(right) - supportNeedScore(left);
      if (byNeed !== 0) return byNeed;
      return formatTeacherStudentLabel(left).localeCompare(formatTeacherStudentLabel(right), "vi");
    }),
    [studentRows],
  );
  const visibleGroups = useMemo(() => groupRowsByClass(scopedRows), [scopedRows]);

  const studiedCount = scopedRows.filter((student) => student.hasActivity).length;
  const weakCount = scopedRows.filter((student) => student.weakTopics.length > 0).length;
  const selectClass = (key) => {
    setActiveClassKey(key);
    setStudentPage(0);
    setQuery("");
    setSelectedStudent(null);
    closeTranscript();
  };

  const openStudent = (student, focus = "support") => {
    setSelectedStudent(student);
    setSelectedSummary(null);
    setDrawerFocus(focus);
    setVisibleChatCount(RECENT_CHAT_LIMIT);
  };

  // Follow a notification link: open its class, then the student once the roster is loaded.
  // State is adjusted while rendering (no effect round-trip), once per navigation.
  const linkScope = link ? classScopes.find((scope) => scope.key === link.key) || null : null;
  if (linkScope && linkClassApplied !== location.key) {
    setLinkClassApplied(location.key);
    if (activeClassKey !== linkScope.key) {
      setActiveClassKey(linkScope.key);
      setStudentPage(0);
      setQuery("");
      setSelectedStudent(null);
      setSelectedSummary(null);
    }
  }
  const linkClassReady = Boolean(linkScope && effectiveActiveClassKey === linkScope.key && !tutoringQuery.isPending);
  const linkUnknownClass = Boolean(link && !linkScope && !classesQuery.isPending);
  if (link && linkStudentApplied !== location.key && (linkClassReady || linkUnknownClass)) {
    setLinkStudentApplied(location.key);
    if (link.studentId) {
      const row = studentRows.find((student) => String(student.studentId || student.id || "") === link.studentId);
      setSelectedStudent(row || {
        id: link.studentId,
        studentId: link.studentId,
        courseId: link.courseId,
        classId: link.classId,
        classKey: link.key,
        classLabel: linkScope?.label || link.classId,
      });
      setSelectedSummary(null);
      setDrawerFocus(link.focus);
      setVisibleChatCount(RECENT_CHAT_LIMIT);
    }
  }
  const linkDone = Boolean(link && linkStudentApplied === location.key);
  useEffect(() => {
    if (!linkDone) return;
    setSearchParams((current) => {
      const next = new URLSearchParams(current);
      LINK_PARAMS.forEach((name) => next.delete(name));
      return next;
    }, { replace: true });
  }, [linkDone, setSearchParams]);
  // The app shell keeps the course and class the teacher is looking at.
  const activeCourseId = activeScope?.courseId || "";
  const activeClassId = activeScope?.classId || "";
  useEffect(() => {
    if (!activeCourseId || !activeClassId) return;
    setCourseId?.(activeCourseId);
    setClassId?.(activeClassId);
  }, [activeClassId, activeCourseId, setClassId, setCourseId]);

  const openTranscript = (summary) => {
    setSelectedSummary({ ...summary, _transcriptKind: "summary" });
  };

  const openSessionTranscript = (session) => {
    setSelectedSummary({
      ...session,
      topic: session.topic || "Học tự do",
      _transcriptKind: "session",
    });
  };

  const closeTranscript = () => {
    setSelectedSummary(null);
  };

  const renderStudentRow = (student) => {
    // The real total; the drawer then shows the newest few and "Hiển thị thêm".
    const chatCount = collectRecentChats(student).length;
    const status = studentTileStatus(student);
    const name = studentDisplayName(student);
    return (
      <article
        key={`${student.classKey}-${student.studentId || student.id}`}
        className={`tt-student-tile tt-student-tile--${status.tone}`}
      >
        <div className="tt-student-tile__tags">
          <Tag color={status.tag.color}>{status.tag.label}</Tag>
          {student.studentCode ? <Tag>{student.studentCode}</Tag> : null}
        </div>
        <div className="tt-student-tile__head">
          <span className="tt-avatar" aria-hidden="true">{studentInitials(student)}</span>
          <div className="tt-student-tile__identity">
            <h4 title={name}>{name}</h4>
            <p title={getPersonEmail(student) || ""}>{getPersonEmail(student) || "Chưa có email"}</p>
          </div>
        </div>
        <p className={`tt-student-tile__activity${student.hasActivity ? "" : " tt-student-tile__activity--muted"}`}>
          {student.activityLabel}
        </p>
        <div className="tt-student-tile__actions">
          <button
            type="button"
            className="tt-student-tile__cta tt-student-tile__cta--primary"
            onClick={() => openStudent(student, "support")}
            aria-label={`Xem gợi ý hỗ trợ cho ${name}`}
          >
            <Lightbulb size={12} aria-hidden="true" /> Gợi ý hỗ trợ
          </button>
          <button
            type="button"
            className="tt-student-tile__cta"
            disabled={chatCount === 0}
            onClick={() => openStudent(student, "chats")}
            aria-label={chatCount === 0
              ? `${name} chưa có đoạn chat`
              : `Xem ${chatCount} đoạn chat của ${name}`}
          >
            <MessageSquareText size={12} aria-hidden="true" />
            {chatCount === 0 ? "Chưa có chat" : `${chatCount} đoạn chat`}
          </button>
        </div>
      </article>
    );
  };

  const selectedStudentLabel = formatTeacherStudentLabel(selectedStudent || selectedSummary, "sinh viên");

  return (
    <div className="portal-section teacher-tutoring-page">
      <PageHeader
        eyebrow="AI Tutor"
        title="Theo dõi AI Tutor theo từng lớp"
        description="Chọn lớp bạn phụ trách, xem gợi ý hỗ trợ và 5 đoạn chat gần nhất của từng sinh viên."
        actions={
          <div className="teacher-tutoring-stats">
            <div>
              <strong>{classScopes.length}</strong>
              <span>Lớp</span>
            </div>
            <div>
              <strong>
                {formatCount(activeScope ? (tutoringQuery.data?.rosterMeta?.totalElements ?? scopedRows.length) : overviewTotalStudents)}
              </strong>
              <span>Sinh viên</span>
            </div>
            {activeScope && (
              <>
                <div>
                  <strong>{studiedCount}</strong>
                  <span>Đã học · trang hiện tại</span>
                </div>
                <div>
                  <strong>{weakCount}</strong>
                  <span>Cần củng cố · trang hiện tại</span>
                </div>
              </>
            )}
          </div>
        }
      />

      <Card className="tt-toolbar" variant="borderless">
        <div className="tt-toolbar__row">
          {activeScope ? (
            <>
              <label className="tt-field tt-field--class">
                <span><GraduationCap size={14} /> Lớp học của bạn</span>
                <Select
                  value={effectiveActiveClassKey || undefined}
                  placeholder="Chọn lớp để xem sinh viên"
                  loading={classesQuery.isFetching}
                  options={classScopes.map((scope) => ({ value: scope.key, label: scope.label }))}
                  onChange={(key) => selectClass(key)}
                />
              </label>
              <label className="tt-field tt-field--search">
                <span><Search size={14} /> Tìm sinh viên</span>
                <Input
                  value={query}
                  onChange={(event) => setQuery(event.target.value)}
                  placeholder="Tìm theo tên, mã sinh viên hoặc email"
                  aria-label="Tìm sinh viên"
                  allowClear
                />
              </label>
              <div className="tt-toolbar__meta">
                <strong><span className="tt-count">{formatCount(tutoringQuery.data?.rosterMeta?.totalElements ?? scopedRows.length)}</span> sinh viên</strong>
                <span>trong {activeScope.label} · chọn sinh viên để xem gợi ý hỗ trợ hoặc đoạn chat gần nhất</span>
              </div>
            </>
          ) : (
            <>
              <label className="tt-field tt-field--search">
                <span><Search size={14} /> Tìm lớp</span>
                <Input
                  value={classQuery}
                  onChange={(event) => setClassQuery(event.target.value)}
                  placeholder="Tìm theo mã môn hoặc mã lớp"
                  aria-label="Tìm lớp"
                  allowClear
                />
              </label>
              <div className="tt-toolbar__meta">
                <strong>{classScopes.length} lớp · <span className="tt-count">{formatCount(overviewTotalStudents)}</span> sinh viên</strong>
                <span>bạn được phân công đứng lớp · chọn một lớp ở bên dưới để xem chi tiết</span>
              </div>
            </>
          )}
        </div>
      </Card>

      {loading && classScopes.length === 0 && (
        <Card className="tt-state" variant="borderless"><Skeleton active paragraph={{ rows: 3 }} /></Card>
      )}
      {!loading && classScopes.length === 0 && (
        <Card className="tt-state" variant="borderless">
          <Empty description="Bạn chưa được phân công lớp nào. Liên hệ quản trị viên để được gán lớp học phần." />
        </Card>
      )}

      {!activeScope && classScopes.length > 0 && (
        <div className="tt-overview">
          <div className="tt-overview__head">
            <h2>Các lớp bạn đang đứng lớp</h2>
            <p>
              {classScopes.length} lớp · <span className="tt-count">{formatCount(overviewTotalStudents)}</span> sinh viên.
              Chọn một lớp để xem danh sách sinh viên, gợi ý hỗ trợ và đoạn chat gần nhất.
            </p>
          </div>
          {filteredOverviewBundles.length === 0 ? (
            <Empty description="Không tìm thấy lớp nào khớp với từ khóa." />
          ) : (
            <div className="tt-class-grid">
              {filteredOverviewBundles.map(({ scope, query, total }) => (
                <Card
                key={scope.key}
                className="tt-class-section tt-class-card"
                variant="borderless"
                style={{ "--class-accent": classAccent(scope.courseId) }}
              >
                  <button
                    type="button"
                    className="tt-class-card__button"
                    aria-label={`Mở lớp ${scope.label}`}
                    onClick={() => selectClass(scope.key)}
                  >
                    <span className="tt-class-card__top">
                      <span className="tt-class-card__icon"><GraduationCap size={20} /></span>
                      <span className="tt-class-card__open">
                        Mở lớp <ArrowRight size={14} />
                      </span>
                    </span>
                    <span className="tt-class-card__course-line">
                      <span className="tt-class-section__course">{scope.courseId}</span>
                      <span className="tt-class-card__meta">
                        <Users size={14} />
                        {query?.isPending
                          ? "Đang đếm sinh viên…"
                          : total > 0
                            ? `${formatCount(total)} sinh viên`
                            : "Chưa có sinh viên ghi danh"}
                      </span>
                    </span>
                    <strong className="tt-class-card__name">{scope.className || scope.classId}</strong>
                  </button>
                </Card>
              ))}
            </div>
          )}
          {overviewLoading && (
            <p className="tt-overview__loading">Đang tải số sinh viên của các lớp...</p>
          )}
        </div>
      )}

      {activeScope && (
        <div className="tt-layout tt-layout--single">
          {weakCount > 0 && (
            <Card className="tt-side-note" variant="borderless">
              <div className="tt-side-note__row">
                <TriangleAlert size={15} />
                <p>
                  <strong>{weakCount} sinh viên cần củng cố</strong> ở trang hiện tại (được xếp lên đầu danh sách).
                  Mở <em>Xem gợi ý hỗ trợ</em> hoặc <em>5 đoạn chat gần nhất</em> để xem chi tiết.
                </p>
              </div>
            </Card>
          )}
          <Card
            className="tt-roster"
            variant="borderless"
            title={(
              <span className="tt-card-title">
                <Users size={16} /> Danh sách sinh viên
              </span>
            )}
            extra={(
              <Button size="small" onClick={() => selectClass("")}>← Tất cả lớp</Button>
            )}
          >
            {loading && <div className="tt-state"><Skeleton active avatar paragraph={{ rows: 2 }} /><Skeleton active avatar paragraph={{ rows: 2 }} /></div>}
            {!loading && scopedRows.length === 0 && (
              <Empty description="Lớp này chưa có sinh viên được ghi danh." />
            )}
            {!loading && scopedRows.length > 0 && visibleGroups.length === 0 && (
              <Empty description="Không tìm thấy sinh viên khớp với từ khóa." />
            )}
            {!loading && visibleGroups.map((group) => (
              <div key={group.key} className="tt-student-grid">
                {group.students.map((student) => renderStudentRow(student))}
              </div>
            ))}
            {!loading && <CollectionPagination collection={rosterPagination} />}
          </Card>
        </div>
      )}

      <Drawer
        title={selectedSummary
          ? "Hội thoại"
          : drawerFocus === "chats"
            ? "Đoạn chat gần nhất"
            : "Gợi ý hỗ trợ"}
        width={760}
        className="teacher-transcript-drawer"
        rootClassName="teacher-transcript-drawer"
        open={Boolean(selectedStudent)}
        onClose={() => {
          setSelectedStudent(null);
          setDrawerFocus("support");
          setVisibleChatCount(RECENT_CHAT_LIMIT);
          closeTranscript();
        }}
      >
        {selectedStudent && !selectedSummary && (() => {
          const allChats = collectRecentChats(selectedStudent);
          const visibleChats = allChats.slice(0, visibleChatCount);
          const hiddenChatCount = allChats.length - visibleChats.length;
          const chatSection = (
            <section className="teacher-detail-section" id="teacher-recent-chats">
              <div className="teacher-detail-section__heading">
                <div>
                  <h3>Đoạn chat gần nhất ({allChats.length})</h3>
                  <p className="teacher-detail-section__hint">
                    {hiddenChatCount > 0
                      ? `Đang hiện ${visibleChats.length}/${allChats.length}.`
                      : "Buổi học và tổng kết gửi giảng viên, mới nhất trước."}
                  </p>
                </div>
              </div>
              {allChats.length === 0 ? (
                <p className="teacher-tutoring-empty">Sinh viên này chưa có đoạn chat với AI Tutor.</p>
              ) : (
                <div className="teacher-detail-stack">
                  {visibleChats.map((item) => (
                    <article key={`${item._chatKind}-${item.id}`} className="teacher-detail-item">
                      <div>
                        <strong>{sessionHeadline(item, selectedStudent.studiedTopics)}</strong>
                        <span>
                          {item._chatKind === "session"
                            ? sessionStatusLabel(item.status)
                            : "Tổng kết gửi giảng viên"}
                          {" · "}
                          {item.studentTurnCount || 0} lượt
                          {item._chatKind === "summary" ? ` · ${supportLevelLabel(item.supportLevel)}` : ""}
                          {formatTutorWhen(chatWhen(item)) ? ` · ${formatTutorWhen(chatWhen(item))}` : ""}
                        </span>
                      </div>
                      {item._chatKind === "summary" && item.summaryText ? <p>{item.summaryText}</p> : null}
                      <button
                        type="button"
                        className="teacher-tutoring-btn"
                        onClick={() => (item._chatKind === "session"
                          ? openSessionTranscript(item)
                          : openTranscript(item))}
                      >
                        {item._chatKind === "session" ? "Xem hội thoại" : "Xem hội thoại đầy đủ"}
                      </button>
                    </article>
                  ))}
                  {hiddenChatCount > 0 && (
                    <Button
                      block
                      className="teacher-detail-more"
                      onClick={() => setVisibleChatCount((count) => count + RECENT_CHAT_LIMIT)}
                    >
                      Hiển thị thêm
                    </Button>
                  )}
                </div>
              )}
            </section>
          );
          const supportSections = (
            <>
              <section className="teacher-detail-section">
                <h3>Cách AI đang hỗ trợ sinh viên</h3>
                <StudentTeachingRagPanel
                  studentId={selectedStudent.studentId || selectedStudent.id || ""}
                  courseId={selectedStudent.courseId || activeScope?.courseId || ""}
                  classId={selectedStudent.classId || activeScope?.classId || ""}
                  triggerToast={triggerToast}
                  masteredTopics={selectedStudent.studiedTopics || selectedStudent.learnedTopics || []}
                  improveTopics={selectedStudent.weakTopics || []}
                  recentResults={selectedStudent.recentQuestions || []}
                />
              </section>

            </>
          );

          return (
            <div className="teacher-student-detail">
              <header className="teacher-detail-hero">
                <span className="teacher-student-card__avatar">{studentInitials(selectedStudent)}</span>
                <div>
                  <strong>{selectedStudentLabel}</strong>
                  <span>
                    {selectedStudent.classLabel ? `${selectedStudent.classLabel} · ` : ""}
                    {getPersonEmail(selectedStudent) || "Chưa có email"}
                  </span>
                </div>
              </header>

              <div className="teacher-detail-tabs">
                <Button
                  type={drawerFocus === "support" ? "primary" : "default"}
                  size="small"
                  icon={<Lightbulb size={13} />}
                  onClick={() => setDrawerFocus("support")}
                >
                  Gợi ý hỗ trợ
                </Button>
                <Button
                  type={drawerFocus === "chats" ? "primary" : "default"}
                  size="small"
                  icon={<MessageSquareText size={13} />}
                  onClick={() => setDrawerFocus("chats")}
                >
                  {allChats.length > RECENT_CHAT_LIMIT
                    ? `${RECENT_CHAT_LIMIT} đoạn chat gần nhất`
                    : "Đoạn chat gần nhất"}
                </Button>
              </div>

              {drawerFocus === "chats" ? chatSection : supportSections}
              {drawerFocus === "support" && allChats.length > 0 && (
                <div className="teacher-detail-section teacher-detail-section--jump">
                  <Button
                    block
                    icon={<MessageSquareText size={14} />}
                    onClick={() => setDrawerFocus("chats")}
                  >
                    {allChats.length > RECENT_CHAT_LIMIT
                      ? `Xem ${RECENT_CHAT_LIMIT} đoạn chat gần nhất`
                      : `Xem ${allChats.length} đoạn chat gần nhất`}
                  </Button>
                </div>
              )}
            </div>
          );
        })()}

        {selectedStudent && selectedSummary && (
          <div className="teacher-transcript">
            <button type="button" className="teacher-tutoring-btn is-secondary" onClick={closeTranscript}>
              ← Quay lại bài đã học
            </button>
            <header className="teacher-detail-hero">
              <span className="teacher-student-card__avatar">{studentInitials(selectedStudent)}</span>
              <div>
                <strong>{sessionHeadline(selectedSummary, selectedStudent.studiedTopics)}</strong>
                <span>{selectedStudentLabel}</span>
              </div>
            </header>
            {transcriptQuery.isPending ? (
              <p className="teacher-transcript__empty">Đang tải hội thoại...</p>
            ) : transcript.length === 0 ? (
              <p className="teacher-transcript__empty">Chưa có tin nhắn trong buổi học này.</p>
            ) : (
              <TeacherTranscriptThread messages={transcript} student={selectedStudent} />
            )}
          </div>
        )}
      </Drawer>
    </div>
  );
}
