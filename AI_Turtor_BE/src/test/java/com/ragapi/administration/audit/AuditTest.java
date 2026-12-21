package com.ragapi.administration.audit;

import com.ragapi.administration.audit.AuditCatalog.TargetType;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AuditTest {

    @Test
    void knownRequestsGetTheirLabel() {
        assertThat(AuditCatalog.describe("DELETE", "/api/admin/users/{userId}"))
                .isEqualTo(new AuditCatalog.Entry("DELETE", TargetType.ACCOUNT, "Xóa tài khoản"));
        assertThat(AuditCatalog.describe("PUT", "/api/admin/semesters/{code}/classes").label())
                .isEqualTo("Gán lớp vào học kỳ");
        assertThat(AuditCatalog.describe("POST", "/api/admin/student-accounts/import").label())
                .isEqualTo("Tạo tài khoản sinh viên từ Excel");
        assertThat(AuditCatalog.size()).isGreaterThan(60);
    }

    @Test
    void otherAdminChangesAreStillKept() {
        var entry = AuditCatalog.describe("POST", "/api/admin/material-import-jobs/{jobId}/retry");
        assertThat(entry.label()).isEqualTo("Thao tác khác");
        assertThat(entry.action()).isEqualTo("CREATE");
        assertThat(entry.target()).isEqualTo(TargetType.MATERIAL);
        assertThat(AuditCatalog.describe("PATCH", "/api/admin/whatever").action()).isEqualTo("UPDATE");
    }

    @Test
    void onlyAdminManagementPathsAreLogged() {
        assertThat(AuditCatalog.isLoggedPath("/api/admin/users/u-1", "/api/admin/users/{userId}")).isTrue();
        assertThat(AuditCatalog.isLoggedPath("/api/students/u-1/profile-details",
                "/api/students/{userId}/profile-details")).isTrue();
        assertThat(AuditCatalog.isLoggedPath("/api/students/u-1/dashboard", null)).isFalse();
        assertThat(AuditCatalog.isLoggedPath("/api/tutor/query", null)).isFalse();
        assertThat(AuditCatalog.isLoggedPath("/api/users/login", null)).isFalse();
        assertThat(AuditCatalog.isLoggedPath("/api/admin/student-accounts/import/preview",
                "/api/admin/student-accounts/import/preview")).isFalse();
        assertThat(AuditCatalog.isWrite("GET")).isFalse();
        assertThat(AuditCatalog.isWrite("PATCH")).isTrue();
    }

    @Test
    void targetAndQueryAreReadable() {
        assertThat(AdminAuditInterceptor.targetId(Map.of("studentId", "s-9", "courseId", "PRO192", "classId", "SE1832")))
                .isEqualTo("PRO192 / SE1832 / s-9");
        assertThat(AdminAuditInterceptor.targetId(Map.of())).isNull();
        assertThat(AdminAuditInterceptor.safeQuery("reason=nghi%20hoc&password=abc&x=1"))
                .isEqualTo("reason=nghi%20hoc&password=***&x=1");
        assertThat(AdminAuditInterceptor.safeQuery(" ")).isNull();
    }

    @Test
    void searchFiltersAreChecked() {
        var none = new AdminAuditService.Filter(null, null, null, null, null, null, null);
        assertThat(AdminAuditService.criteria(none).getCriteriaObject()).isEmpty();
        var full = new AdminAuditService.Filter(LocalDate.parse("2026-12-01"), LocalDate.parse("2026-12-21"),
                "admin-1", "ACCOUNT", "DELETE", false, "a.b");
        String json = AdminAuditService.criteria(full).getCriteriaObject().toString();
        assertThat(json).contains("admin-1", "ACCOUNT", "DELETE", "success=false", "$or", "label");
        assertThatThrownBy(() -> AdminAuditService.criteria(new AdminAuditService.Filter(
                LocalDate.parse("2026-12-21"), LocalDate.parse("2026-12-01"), null, null, null, null, null)))
                .hasMessageContaining("Ngày kết thúc");
        assertThatThrownBy(() -> AdminAuditService.criteria(new AdminAuditService.Filter(
                null, null, null, "PLANET", null, null, null))).hasMessageContaining("Loại đối tượng");
        assertThatThrownBy(() -> AdminAuditService.criteria(new AdminAuditService.Filter(
                null, null, null, null, "READ", null, null))).hasMessageContaining("Loại thao tác");
    }
}
