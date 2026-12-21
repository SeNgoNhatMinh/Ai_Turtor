package com.ragapi.administration.accounts;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

/** SecurityConfig limits /api/admin/** to ADMIN. */
@RestController
@RequiredArgsConstructor
@Tag(name = "Admin student accounts from Excel", description = "Check a sheet, then create the valid accounts")
public class StudentAccountImportController {

    private static final String BASE = "/api/admin/student-accounts/import";
    private final StudentAccountImportService service;

    @GetMapping(BASE + "/template.xlsx")
    @Operation(summary = "Empty Excel template with the column names and a help sheet")
    public ResponseEntity<byte[]> template() throws IOException {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"mau-tao-tai-khoan-sinh-vien.xlsx\"")
                .contentType(MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(service.template());
    }

    @PostMapping(value = BASE + "/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Check every row; nothing is saved")
    public StudentAccountImportService.Preview preview(@RequestParam("file") MultipartFile file) {
        return service.preview(file);
    }

    @PostMapping(value = BASE, consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Create the valid rows; the temporary passwords are in this answer only")
    public ResponseEntity<StudentAccountImportService.ImportResult> create(@RequestParam("file") MultipartFile file) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.create(file));
    }
}
