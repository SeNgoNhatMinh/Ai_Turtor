package com.ragapi.administration;

import com.ragapi.administration.accounts.EnrollmentAccountLinker;
import com.ragapi.administration.accounts.StudentAccountImportService;
import com.ragapi.administration.accounts.StudentAccountImportService.RowStatus;
import com.ragapi.entity.User;
import com.ragapi.repository.UserRepository;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class StudentAccountImportServiceTest {

    private final UserRepository users = mock(UserRepository.class);
    private final MongoTemplate mongo = mock(MongoTemplate.class);
    private final PasswordEncoder encoder = mock(PasswordEncoder.class);
    private final EnrollmentAccountLinker linker = mock(EnrollmentAccountLinker.class);
    private StudentAccountImportService service;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(Instant.parse("2026-12-21T03:00:00Z"), ZoneId.of("Asia/Ho_Chi_Minh"));
        service = new StudentAccountImportService(users, mongo, encoder, clock, linker);
        when(encoder.encode(anyString())).thenAnswer(inv -> "hash:" + inv.getArgument(0));
        when(mongo.find(any(Query.class), eq(User.class))).thenReturn(List.of(
                User.builder().email("Taken@School.edu.vn").build()));
        when(users.findByStudentCodeIn(any())).thenReturn(List.of(User.builder().studentCode("SE000001").build()));
    }

    private static MockMultipartFile sheet(String name, String[] header, String[]... rows) throws IOException {
        try (Workbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("Sinh viên");
            Row head = sheet.createRow(0);
            for (int i = 0; i < header.length; i++) head.createCell(i).setCellValue(header[i]);
            for (int r = 0; r < rows.length; r++) {
                Row row = sheet.createRow(r + 1);
                for (int c = 0; c < rows[r].length; c++) {
                    if (rows[r][c] != null) row.createCell(c).setCellValue(rows[r][c]);
                }
            }
            workbook.write(out);
            return new MockMultipartFile("file", name, "application/octet-stream", out.toByteArray());
        }
    }

    private static final String[] HEADER = {"Họ và tên", "Email", "MSSV", "Số điện thoại"};

    @Test
    void previewChecksEveryRowAndSavesNothing() throws IOException {
        var preview = service.preview(sheet("ds.xlsx", HEADER,
                new String[]{"Nguyễn Văn An", "An.NV@school.edu.vn", "se123456", "0901 234 567"},
                new String[]{"Trần Bình", "an.nv@school.edu.vn", null, null},
                new String[]{null, "not-an-email", "SE12", "abc"},
                new String[]{"Lê Chi", "taken@school.edu.vn", "SE000001", null},
                new String[]{"Phạm Dũng", "dung@school.edu.vn", "SE123456", null},
                new String[]{null, null, null, null},
                new String[]{"Hoa", "hoa@school.edu.vn", null, null}));

        assertThat(preview.totalRows()).isEqualTo(6);
        assertThat(preview.validCount()).isEqualTo(2);
        var rows = preview.rows();
        assertThat(rows.get(0).status()).isEqualTo(RowStatus.VALID);
        assertThat(rows.get(0).email()).isEqualTo("an.nv@school.edu.vn");
        assertThat(rows.get(0).studentCode()).isEqualTo("SE123456");
        assertThat(rows.get(1).errors()).containsExactly("Email trùng với dòng 2.");
        assertThat(rows.get(2).errors()).containsExactly("Thiếu họ và tên.", "Email không đúng định dạng.",
                "MSSV phải có dạng SE + 6 chữ số.", "Số điện thoại không hợp lệ.");
        assertThat(rows.get(3).errors()).containsExactly("Email đã có tài khoản.", "MSSV đã có tài khoản.");
        assertThat(rows.get(4).errors()).containsExactly("MSSV trùng với dòng 2.");
        assertThat(rows.get(5).rowNumber()).isEqualTo(8);
        assertThat(rows.get(5).status()).isEqualTo(RowStatus.VALID);
        verify(users, never()).saveAll(any());
        verify(linker, never()).linkNewAccounts(any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void createsOnlyValidRowsWithTemporaryPasswords() throws IOException {
        when(users.existsByStudentCode(anyString())).thenReturn(false);
        var result = service.create(sheet("ds.XLSX", new String[]{"Full name", "E-mail", "Student code"},
                new String[]{"Nguyễn Văn An", "an@school.edu.vn", "SE123456"},
                new String[]{"Hoa", "hoa@school.edu.vn", ""},
                new String[]{"Bad", "bad", ""}));

        assertThat(result.createdCount()).isEqualTo(2);
        assertThat(result.skippedCount()).isEqualTo(1);
        var created = result.created();
        assertThat(created.get(0).studentCode()).isEqualTo("SE123456");
        assertThat(created.get(1).studentCode()).matches("SE\\d{6}").isNotEqualTo("SE123456");
        assertThat(created.get(0).temporaryPassword()).hasSize(10).doesNotContainPattern("[01lIO]");

        ArgumentCaptor<List<User>> saved = ArgumentCaptor.forClass(List.class);
        verify(users).saveAll(saved.capture());
        User first = saved.getValue().get(0);
        assertThat(first.getRole()).isEqualTo("STUDENT");
        assertThat(first.getIsActive()).isTrue();
        assertThat(first.getPassword()).isEqualTo("hash:" + created.get(0).temporaryPassword());
        assertThat(first.getEmail()).isEqualTo("an@school.edu.vn");
        // Class enrollments made earlier with the code or email are linked to the new accounts.
        verify(linker).linkNewAccounts(saved.getValue());
    }

    @Test
    void rejectsWrongFiles() throws IOException {
        assertThatThrownBy(() -> service.preview(sheet("ds.xls", HEADER, new String[]{"A", "a@b.vn"})))
                .hasMessageContaining(".xlsx");
        assertThatThrownBy(() -> service.preview(sheet("ds.xlsx", new String[]{"Tên lớp", "Email"},
                new String[]{"A", "a@b.vn"})))
                .hasMessageContaining("Thiếu cột: Họ và tên");
        assertThatThrownBy(() -> service.preview(sheet("ds.xlsx", HEADER)))
                .hasMessageContaining("chưa có sinh viên");
        assertThatThrownBy(() -> service.preview(new MockMultipartFile("file", "ds.xlsx", "x", "not excel".getBytes())))
                .hasMessageContaining("Không đọc được tệp Excel");
        String[][] many = new String[1001][];
        for (int i = 0; i < many.length; i++) many[i] = new String[]{"SV " + i, "sv" + i + "@b.vn"};
        assertThatThrownBy(() -> service.preview(sheet("ds.xlsx", HEADER, many)))
                .hasMessageContaining("hơn 1000");
    }

    @Test
    void templateHasTheColumnsAndAHelpSheet() throws IOException {
        try (Workbook workbook = new XSSFWorkbook(new java.io.ByteArrayInputStream(service.template()))) {
            Row header = workbook.getSheetAt(0).getRow(0);
            assertThat(header.getCell(0).getStringCellValue()).isEqualTo("Họ và tên");
            assertThat(header.getCell(2).getStringCellValue()).isEqualTo("MSSV");
            assertThat(workbook.getSheetAt(0).getLastRowNum()).isZero();
            assertThat(workbook.getSheetName(1)).isEqualTo("Hướng dẫn");
        }
    }
}
