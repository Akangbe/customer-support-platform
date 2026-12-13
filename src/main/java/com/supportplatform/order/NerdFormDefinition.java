package com.supportplatform.order;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The NERD registration form, from RitaRock's own WhatsApp template. The
 * frontend has the same keys and rules (src/features/nerd-form/fields.ts):
 * change both together. The server's check is the one that counts.
 */
public final class NerdFormDefinition {

    public enum Type { TEXT, EMAIL, PHONE, DATE, NIN, SELECT, TEXTAREA, PASSWORD }

    public record FieldDef(String key, String label, String section, Type type, List<String> options) {
    }

    public static final List<String> NIGERIAN_STATES = List.of(
            "Abia", "Adamawa", "Akwa Ibom", "Anambra", "Bauchi", "Bayelsa", "Benue", "Borno", "Cross River", "Delta",
            "Ebonyi", "Edo", "Ekiti", "Enugu", "Gombe", "Imo", "Jigawa", "Kaduna", "Kano", "Katsina", "Kebbi", "Kogi",
            "Kwara", "Lagos", "Nasarawa", "Niger", "Ogun", "Ondo", "Osun", "Oyo", "Plateau", "Rivers", "Sokoto",
            "Taraba", "Yobe", "Zamfara", "FCT (Abuja)");

    private static final List<String> TITLES = List.of("Mr", "Mrs", "Miss", "Ms", "Dr", "Prof", "Engr");

    // TODO(RitaRock): which NERD fields are optional is not yet known, so every
    // field is required. Add keys here (and in the frontend) once confirmed.
    public static final Set<String> OPTIONAL_KEYS = Set.of();

    private static final Pattern PHONE = Pattern.compile("^(0\\d{10}|\\+234\\d{10})$");
    private static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
    private static final Pattern NIN = Pattern.compile("^\\d{11}$");
    private static final int MAX_TEXT = 500;

    public static final List<FieldDef> FIELDS;

    static {
        List<FieldDef> f = new ArrayList<>();
        String s = "Personal information";
        f.add(select("title", "Title", s, TITLES));
        f.add(text("firstName", "First name", s));
        f.add(text("middleName", "Middle name", s));
        f.add(text("surname", "Surname", s));
        f.add(select("sex", "Sex", s, List.of("Male", "Female")));
        f.add(new FieldDef("dateOfBirth", "Date of birth", s, Type.DATE, List.of()));
        f.add(select("maritalStatus", "Marital status", s, List.of("Single", "Married", "Divorced", "Widowed")));
        f.add(new FieldDef("nin", "NIN", s, Type.NIN, List.of()));
        s = "Contact information";
        f.add(text("nationality", "Nationality", s));
        f.add(select("stateOfOrigin", "State of origin", s, NIGERIAN_STATES));
        f.add(text("lga", "LGA", s));
        f.add(new FieldDef("residentialAddress", "Residential address", s, Type.TEXTAREA, List.of()));
        f.add(text("townCity", "Town / city", s));
        f.add(new FieldDef("email", "Email address", s, Type.EMAIL, List.of()));
        f.add(new FieldDef("phone", "Phone number", s, Type.PHONE, List.of()));
        s = "Next of kin";
        f.add(text("nokName", "Name", s));
        f.add(new FieldDef("nokPhone", "Phone number", s, Type.PHONE, List.of()));
        f.add(new FieldDef("nokEmail", "Email address", s, Type.EMAIL, List.of()));
        s = "Academic data";
        f.add(text("institution", "Institution name", s));
        f.add(text("faculty", "Faculty", s));
        f.add(text("department", "Department", s));
        f.add(text("programmeCategory", "Programme category", s));
        f.add(text("programmeType", "Programme type", s));
        f.add(text("matricNumber", "Matriculation number", s));
        f.add(text("courseOfStudy", "Course of study", s));
        f.add(new FieldDef("projectTopic", "Project topic", s, Type.TEXTAREA, List.of()));
        addPerson(f, "sup", "Supervisor");
        addPerson(f, "hod", "Head of department");
        FIELDS = List.copyOf(f);
    }

    private NerdFormDefinition() {
    }

    private static void addPerson(List<FieldDef> f, String prefix, String section) {
        f.add(select(prefix + "Title", "Title", section, TITLES));
        f.add(text(prefix + "FirstName", "First name", section));
        f.add(text(prefix + "MiddleName", "Middle name", section));
        f.add(text(prefix + "Surname", "Surname", section));
        f.add(new FieldDef(prefix + "Phone", "Phone number", section, Type.PHONE, List.of()));
        f.add(new FieldDef(prefix + "Email", "Email", section, Type.EMAIL, List.of()));
    }

    private static FieldDef text(String key, String label, String section) {
        return new FieldDef(key, label, section, Type.TEXT, List.of());
    }

    private static FieldDef select(String key, String label, String section, List<String> options) {
        return new FieldDef(key, label, section, Type.SELECT, options);
    }

    /** An error message for the value, or empty when it is acceptable. */
    public static Optional<String> validate(FieldDef field, String raw, LocalDate today) {
        String value = raw == null ? "" : raw.trim();
        if (value.isEmpty()) {
            return OPTIONAL_KEYS.contains(field.key()) ? Optional.empty() : Optional.of("Required");
        }
        if (value.length() > MAX_TEXT) {
            return Optional.of("Too long");
        }
        String compact = value.replaceAll("[\\s-]", "");
        return switch (field.type()) {
            case NIN -> NIN.matcher(value).matches() ? Optional.empty() : Optional.of("NIN must be exactly 11 digits");
            case EMAIL -> EMAIL.matcher(value).matches() ? Optional.empty() : Optional.of("Enter a valid email address");
            case PHONE -> PHONE.matcher(compact).matches() ? Optional.empty() : Optional.of("Use 0XXXXXXXXXX or +234XXXXXXXXXX");
            case DATE -> isPastDate(value, today) ? Optional.empty() : Optional.of("Enter a real date of birth");
            case SELECT -> field.options().contains(value) ? Optional.empty() : Optional.of("Pick one of the options");
            default -> Optional.empty();
        };
    }

    private static boolean isPastDate(String value, LocalDate today) {
        if (!value.matches("\\d{4}-\\d{2}-\\d{2}")) {
            return false;
        }
        try {
            LocalDate date = LocalDate.parse(value);
            return date.getYear() >= 1900 && date.isBefore(today);
        } catch (DateTimeException e) {
            return false;
        }
    }
}
