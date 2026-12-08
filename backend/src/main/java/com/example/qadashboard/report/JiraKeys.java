package com.example.qadashboard.report;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Finds Jira keys such as QA-123 in test titles, tags, annotations and display names. */
public final class JiraKeys {

    private static final Pattern KEY = Pattern.compile("(?<![A-Za-z0-9])([A-Z][A-Z0-9]+-\\d+)(?![0-9])");

    private JiraKeys() {}

    public static Set<String> in(String... texts) {
        Set<String> keys = new LinkedHashSet<>();
        for (String t : texts) {
            if (t == null) continue;
            Matcher m = KEY.matcher(t);
            while (m.find()) keys.add(m.group(1));
        }
        return keys;
    }
}
