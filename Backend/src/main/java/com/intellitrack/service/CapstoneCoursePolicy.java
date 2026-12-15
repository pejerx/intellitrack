package com.intellitrack.service;

import java.util.Locale;
import java.util.Map;

/**
 * University course catalogue. IT332 and IT411 keep their fixed names and on/off-semester section rules.
 * Coordinators may add other subjects; those only need a well-formed code and a name.
 * Section identifiers are never numerically normalized.
 */
public final class CapstoneCoursePolicy {
    private static final Map<String, String> COURSES = Map.of("IT332", "Capstone and Research 1", "IT411", "Capstone and Research 2");
    private CapstoneCoursePolicy() {}

    public static boolean isCapstone(String code) {
        return code != null && COURSES.containsKey(code.trim().toUpperCase(Locale.ROOT));
    }

    public static String code(String value) {
        String code = value == null ? "" : value.trim().toUpperCase(Locale.ROOT).replaceAll("\\s+", " ");
        if (COURSES.containsKey(code)) return code;
        if (!code.matches("[A-Z0-9][A-Z0-9 -]{1,19}"))
            throw new IllegalArgumentException("Enter a subject code of 2-20 letters, digits, spaces or hyphens, such as IT332 or CS101.");
        // A one-character slip on a capstone code (IT322, IT441) is almost always a typo, not a new subject.
        for (String known : COURSES.keySet())
            if (oneCharacterApart(code, known))
                throw new IllegalArgumentException("Unknown subject code '" + code + "'. Did you mean " + known + " (" + COURSES.get(known) + ")?");
        return code;
    }

    public static String name(String code, String suppliedName) {
        String normalized = suppliedName == null ? "" : suppliedName.trim().replaceAll("\\s+", " ");
        String expected = COURSES.get(code(code));
        if (expected == null) {
            if (normalized.isEmpty() || normalized.length() > 255) throw new IllegalArgumentException("Enter a subject name of up to 255 characters");
            return normalized;
        }
        String alias = expected.replace(" and Research", "");
        if (!expected.equalsIgnoreCase(normalized) && !alias.equalsIgnoreCase(normalized))
            throw new IllegalArgumentException(code + " must be named " + expected);
        return expected;
    }

    /** Validates the name of a section being created or imported. */
    public static void section(String code,String term,String section) {
        if (!isCapstone(code)) {
            if (section == null || section.isBlank() || section.trim().length() > 255) throw new IllegalArgumentException("Section name is required (up to 255 characters)");
            return;
        }
        boolean off=offSemester(code,term);
        if(section==null||!section.matches(off?"G0[1-9][0-9]*":"G[1-9][0-9]*"))
            throw new IllegalArgumentException(code+" in "+term+" requires "+(off?"off-semester sections such as G01/G02":"on-semester sections such as G1/G2")+". Correct the section; identifiers are never merged automatically.");
    }

    public static boolean offSemester(String code, String term) {
        if (!isCapstone(code)) return false;
        String normalized = TrackingPolicy.term(term);
        String regularSemester = code(code).equals("IT332") ? "2" : "1";
        return normalized != null && !normalized.endsWith(" / " + regularSemester);
    }

    private static boolean oneCharacterApart(String a, String b) {
        if (a.length() != b.length() || a.equals(b)) return false;
        int differences = 0;
        for (int i = 0; i < a.length(); i++) if (a.charAt(i) != b.charAt(i) && ++differences > 1) return false;
        return true;
    }
}
