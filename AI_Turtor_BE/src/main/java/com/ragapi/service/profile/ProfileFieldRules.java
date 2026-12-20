package com.ragapi.service.profile;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Set;
import java.util.regex.Pattern;

/** Cleans and checks one profile value. Shared by the student and the staff profile. */
public final class ProfileFieldRules {

    private static final Set<String> DATE_FIELDS = Set.of("dateOfBirth", "joinDate");
    private static final Set<String> EMAIL_FIELDS = Set.of("secondaryEmail");
    // Saved without separators: 0901 234 567 is stored as 0901234567.
    private static final Set<String> PHONE_FIELDS = Set.of("homePhone");
    private static final Pattern SEPARATORS = Pattern.compile("[\\s.()-]");
    private static final Pattern PHONE = Pattern.compile("^(0|\\+84)[0-9]{9,10}$");
    private static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
    private static final Pattern YEARS = Pattern.compile("^[0-5]?[0-9]$|^60$");
    private static final Pattern YEAR = Pattern.compile("^[0-9]{4}$");
    private static final int FIRST_GRADUATION_YEAR = 1950;
    private static final int MAX_LENGTH = 300;

    private ProfileFieldRules() {
    }

    /** The value to store, or null when it is blank. Throws IllegalArgumentException when it is invalid. */
    public static String normalize(String field, String raw) {
        String value = raw.trim();
        if (PHONE_FIELDS.contains(field)) {
            value = SEPARATORS.matcher(value).replaceAll("");
        }
        if (value.isEmpty()) {
            return null;
        }
        if (value.length() > MAX_LENGTH) {
            throw new IllegalArgumentException(field + " must be at most " + MAX_LENGTH + " characters");
        }
        if (DATE_FIELDS.contains(field)) {
            checkDate(field, value);
        }
        if (EMAIL_FIELDS.contains(field) && !EMAIL.matcher(value).matches()) {
            throw new IllegalArgumentException(field + " must be a valid email");
        }
        if (PHONE_FIELDS.contains(field) && !PHONE.matcher(value).matches()) {
            throw new IllegalArgumentException(field + " must be a valid phone number");
        }
        if ("experienceYears".equals(field) && !YEARS.matcher(value).matches()) {
            throw new IllegalArgumentException(field + " must be a whole number from 0 to 60");
        }
        if ("graduationYear".equals(field)) {
            checkGraduationYear(value);
        }
        return value;
    }

    private static void checkGraduationYear(String value) {
        int thisYear = LocalDate.now().getYear();
        if (!YEAR.matcher(value).matches()
                || Integer.parseInt(value) < FIRST_GRADUATION_YEAR || Integer.parseInt(value) > thisYear) {
            throw new IllegalArgumentException(
                    "graduationYear must be a year from " + FIRST_GRADUATION_YEAR + " to " + thisYear);
        }
    }

    private static void checkDate(String field, String value) {
        LocalDate date;
        try {
            date = LocalDate.parse(value);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException(field + " must be a date in yyyy-MM-dd format");
        }
        if ("dateOfBirth".equals(field) && !date.isBefore(LocalDate.now())) {
            throw new IllegalArgumentException("dateOfBirth must be in the past");
        }
    }
}
