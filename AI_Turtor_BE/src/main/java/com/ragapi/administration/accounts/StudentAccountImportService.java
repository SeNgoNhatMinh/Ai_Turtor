package com.ragapi.administration.accounts;

import com.ragapi.administration.common.Text;
import com.ragapi.entity.User;
import com.ragapi.repository.UserRepository;
import com.ragapi.util.StudentCodeAllocator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Collation;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Creates student accounts from an Excel sheet: Họ và tên, Email, MSSV (optional), Số điện thoại
 * (optional). Preview checks every row and writes nothing; import checks again and creates only the
 * valid rows. Each new account gets a temporary password, returned once so the admin can hand it over.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StudentAccountImportService {

    static final int MAX_ROWS = 1000;
    static final long MAX_BYTES = 2L * 1024 * 1024;
    static final Pattern EMAIL = Pattern.compile("[^\\s@]+@[^\\s@]+\\.[^\\s@]+");
    static final Pattern PHONE = Pattern.compile("\\+?[0-9 .-]{8,20}");
    static final List<String> HEADERS = List.of("Họ và tên", "Email", "MSSV", "Số điện thoại");
    private static final String TEMP_PASSWORD_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789";
    private static final int TEMP_PASSWORD_LENGTH = 10;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final UserRepository userRepository;
    private final MongoTemplate mongoTemplate;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;
    private final EnrollmentAccountLinker enrollmentAccountLinker;

    public enum RowStatus { VALID, ERROR }

    public record ParsedRow(int rowNumber, String fullName, String email, String studentCode, String phone) {
    }

    public record CheckedRow(int rowNumber, String fullName, String email, String studentCode, String phone,
                             RowStatus status, List<String> errors) {
    }

    public record Preview(int totalRows, int validCount, int errorCount, List<CheckedRow> rows) {
    }

    public record CreatedAccount(int rowNumber, String userId, String fullName, String email, String studentCode,
                                 String temporaryPassword) {
    }

    public record ImportResult(int totalRows, int createdCount, int skippedCount, List<CreatedAccount> created,
                               List<CheckedRow> skipped) {
    }

    public Preview preview(MultipartFile file) {
        List<CheckedRow> rows = check(read(file));
        int valid = (int) rows.stream().filter(r -> r.status() == RowStatus.VALID).count();
        return new Preview(rows.size(), valid, rows.size() - valid, rows);
    }

    public ImportResult create(MultipartFile file) {
        List<CheckedRow> rows = check(read(file));
        List<CheckedRow> skipped = rows.stream().filter(r -> r.status() == RowStatus.ERROR).toList();
        Set<String> codesTaken = new HashSet<>();
        rows.stream().map(CheckedRow::studentCode).filter(c -> c != null).forEach(codesTaken::add);
        LocalDateTime now = LocalDateTime.now(clock);
        List<CreatedAccount> created = new ArrayList<>();
        List<User> users = new ArrayList<>();
        for (CheckedRow row : rows) {
            if (row.status() != RowStatus.VALID) continue;
            String code = row.studentCode();
            if (code == null) {
                code = StudentCodeAllocator.allocateForRole("STUDENT",
                        candidate -> codesTaken.contains(candidate) || userRepository.existsByStudentCode(candidate));
                codesTaken.add(code);
            }
            String password = temporaryPassword();
            User user = User.builder()
                    .id(UUID.randomUUID().toString())
                    .email(row.email())
                    .password(passwordEncoder.encode(password))
                    .fullName(row.fullName())
                    .phone(row.phone())
                    .studentCode(code)
                    .role("STUDENT")
                    .isActive(true)
                    .isEmailVerified(false)
                    .createdAt(now)
                    .updatedAt(now)
                    .build();
            users.add(user);
            created.add(new CreatedAccount(row.rowNumber(), user.getId(), user.getFullName(), user.getEmail(), code,
                    password));
        }
        if (!users.isEmpty()) {
            userRepository.saveAll(users);
            log.info("Admin created {} student accounts from Excel ({} rows skipped)", users.size(), skipped.size());
            // Students already put in a class by code or email get the new account id on that row.
            enrollmentAccountLinker.linkNewAccounts(users);
        }
        return new ImportResult(rows.size(), created.size(), skipped.size(), created, skipped);
    }

    public byte[] template() throws IOException {
        try (Workbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("Sinh viên");
            CellStyle bold = workbook.createCellStyle();
            Font font = workbook.createFont();
            font.setBold(true);
            bold.setFont(font);
            Row header = sheet.createRow(0);
            for (int i = 0; i < HEADERS.size(); i++) {
                Cell cell = header.createCell(i);
                cell.setCellValue(HEADERS.get(i));
                cell.setCellStyle(bold);
                sheet.setColumnWidth(i, 28 * 256);
            }
            Sheet help = workbook.createSheet("Hướng dẫn");
            String[] lines = {
                    "Điền từ dòng 2 của trang \"Sinh viên\". Mỗi dòng là một sinh viên, tối đa " + MAX_ROWS + " dòng.",
                    "Họ và tên, Email: bắt buộc. Email chưa được dùng cho tài khoản nào.",
                    "MSSV: không bắt buộc, dạng SE + 6 chữ số (ví dụ SE123456). Để trống thì hệ thống tự cấp.",
                    "Số điện thoại: không bắt buộc.",
                    "Ví dụ: Nguyễn Văn An | an.nv@example.edu.vn | SE123456 | 0901234567"};
            for (int i = 0; i < lines.length; i++) {
                help.createRow(i).createCell(0).setCellValue(lines[i]);
            }
            help.setColumnWidth(0, 100 * 256);
            workbook.write(out);
            return out.toByteArray();
        }
    }

    List<ParsedRow> read(MultipartFile file) {
        if (file == null || file.isEmpty()) throw new IllegalArgumentException("Chọn tệp Excel (.xlsx).");
        String name = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().toLowerCase(Locale.ROOT);
        if (!name.endsWith(".xlsx")) throw new IllegalArgumentException("Chỉ nhận tệp .xlsx.");
        if (file.getSize() > MAX_BYTES) throw new IllegalArgumentException("Tệp lớn hơn 2 MB.");
        try (InputStream in = file.getInputStream(); Workbook workbook = WorkbookFactory.create(in)) {
            return read(workbook.getSheetAt(0));
        } catch (IOException | RuntimeException e) {
            if (e instanceof IllegalArgumentException illegal) throw illegal;
            throw new IllegalArgumentException("Không đọc được tệp Excel. Hãy dùng tệp mẫu.");
        }
    }

    static List<ParsedRow> read(Sheet sheet) {
        DataFormatter formatter = new DataFormatter();
        Row header = sheet.getRow(sheet.getFirstRowNum());
        if (header == null) throw new IllegalArgumentException("Tệp trống.");
        Map<String, Integer> columns = new HashMap<>();
        for (Cell cell : header) {
            String field = field(formatter.formatCellValue(cell));
            if (field != null) columns.putIfAbsent(field, cell.getColumnIndex());
        }
        List<String> missing = new ArrayList<>();
        if (!columns.containsKey("fullName")) missing.add("Họ và tên");
        if (!columns.containsKey("email")) missing.add("Email");
        if (!missing.isEmpty()) {
            throw new IllegalArgumentException("Thiếu cột: " + String.join(", ", missing) + ". Hãy dùng tệp mẫu.");
        }
        List<ParsedRow> rows = new ArrayList<>();
        for (int i = header.getRowNum() + 1; i <= sheet.getLastRowNum(); i++) {
            Row row = sheet.getRow(i);
            String fullName = value(row, columns.get("fullName"), formatter);
            String email = value(row, columns.get("email"), formatter);
            String code = value(row, columns.get("studentCode"), formatter);
            String phone = value(row, columns.get("phone"), formatter);
            if (fullName == null && email == null && code == null && phone == null) continue;
            if (rows.size() == MAX_ROWS) {
                throw new IllegalArgumentException("Tệp có hơn " + MAX_ROWS + " sinh viên. Hãy chia thành nhiều tệp.");
            }
            rows.add(new ParsedRow(i + 1, fullName, email, code, phone));
        }
        if (rows.isEmpty()) throw new IllegalArgumentException("Tệp chưa có sinh viên nào (từ dòng 2).");
        return rows;
    }

    List<CheckedRow> check(List<ParsedRow> parsed) {
        Set<String> emails = new HashSet<>();
        Set<String> codes = new HashSet<>();
        for (ParsedRow row : parsed) {
            if (row.email() != null) emails.add(row.email().toLowerCase(Locale.ROOT));
            if (row.studentCode() != null) codes.add(row.studentCode().toUpperCase(Locale.ROOT));
        }
        Set<String> usedEmails = existingEmails(emails);
        Set<String> usedCodes = new HashSet<>();
        if (!codes.isEmpty()) {
            userRepository.findByStudentCodeIn(codes).forEach(u -> usedCodes.add(u.getStudentCode()));
        }
        Map<String, Integer> emailRow = new HashMap<>();
        Map<String, Integer> codeRow = new HashMap<>();
        List<CheckedRow> checked = new ArrayList<>();
        for (ParsedRow row : parsed) {
            List<String> errors = new ArrayList<>();
            String fullName = row.fullName();
            if (fullName == null) errors.add("Thiếu họ và tên.");
            else if (fullName.length() > 100) errors.add("Họ và tên tối đa 100 ký tự.");

            String email = row.email() == null ? null : row.email().toLowerCase(Locale.ROOT);
            if (email == null) {
                errors.add("Thiếu email.");
            } else if (email.length() > 254 || !EMAIL.matcher(email).matches()) {
                errors.add("Email không đúng định dạng.");
            } else if (usedEmails.contains(email)) {
                errors.add("Email đã có tài khoản.");
            } else if (emailRow.containsKey(email)) {
                errors.add("Email trùng với dòng " + emailRow.get(email) + ".");
            } else {
                emailRow.put(email, row.rowNumber());
            }

            String code = row.studentCode() == null ? null : row.studentCode().toUpperCase(Locale.ROOT);
            if (code != null) {
                if (!StudentCodeAllocator.isStudentCode(code)) {
                    errors.add("MSSV phải có dạng SE + 6 chữ số.");
                } else if (usedCodes.contains(code)) {
                    errors.add("MSSV đã có tài khoản.");
                } else if (codeRow.containsKey(code)) {
                    errors.add("MSSV trùng với dòng " + codeRow.get(code) + ".");
                } else {
                    codeRow.put(code, row.rowNumber());
                }
            }

            String phone = row.phone();
            if (phone != null && !PHONE.matcher(phone).matches()) {
                errors.add("Số điện thoại không hợp lệ.");
            }
            checked.add(new CheckedRow(row.rowNumber(), fullName, email, code, phone,
                    errors.isEmpty() ? RowStatus.VALID : RowStatus.ERROR, List.copyOf(errors)));
        }
        return checked;
    }

    /** Emails already used, compared without case (old accounts may have upper-case letters). */
    private Set<String> existingEmails(Set<String> emails) {
        Set<String> used = new HashSet<>();
        if (emails.isEmpty()) return used;
        Query query = new Query(Criteria.where("email").in(emails)).collation(Collation.of("en").strength(2));
        query.fields().include("email");
        for (User user : mongoTemplate.find(query, User.class)) {
            if (user.getEmail() != null) used.add(user.getEmail().toLowerCase(Locale.ROOT));
        }
        return used;
    }

    private static String field(String header) {
        String h = Text.fold(header).replaceAll("[^a-z0-9]", "");
        return switch (h) {
            case "hovaten", "hoten", "ten", "fullname", "name", "studentname" -> "fullName";
            case "email", "mail", "studentemail" -> "email";
            case "mssv", "masinhvien", "masv", "studentcode", "code" -> "studentCode";
            case "sodienthoai", "sdt", "dienthoai", "phone", "phonenumber" -> "phone";
            default -> null;
        };
    }

    private static String value(Row row, Integer column, DataFormatter formatter) {
        if (row == null || column == null) return null;
        Cell cell = row.getCell(column);
        return cell == null ? null : Text.trim(formatter.formatCellValue(cell));
    }

    private static String temporaryPassword() {
        StringBuilder password = new StringBuilder(TEMP_PASSWORD_LENGTH);
        for (int i = 0; i < TEMP_PASSWORD_LENGTH; i++) {
            password.append(TEMP_PASSWORD_CHARS.charAt(RANDOM.nextInt(TEMP_PASSWORD_CHARS.length())));
        }
        return password.toString();
    }
}
