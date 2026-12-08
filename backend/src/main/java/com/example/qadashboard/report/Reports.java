package com.example.qadashboard.report;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.example.qadashboard.collector.CaseResult;

/** Reads every JUnit XML and Playwright JSON report inside a zip, such as a GitHub Actions artifact. */
public final class Reports {

    private static final Logger log = LoggerFactory.getLogger(Reports.class);
    /** Cap on what one archive may expand to, so a hostile artifact can't exhaust memory. */
    static final long MAX_UNZIPPED_BYTES = 200L * 1024 * 1024;

    private Reports() {}

    public static List<CaseResult> fromZip(byte[] zip) throws IOException {
        List<CaseResult> out = new ArrayList<>();
        long total = 0;
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip))) {
            ZipEntry e;
            byte[] chunk = new byte[64 * 1024];
            while ((e = in.getNextEntry()) != null) {
                String name = e.getName().toLowerCase();
                if (e.isDirectory() || !(name.endsWith(".xml") || name.endsWith(".json"))) continue;
                ByteArrayOutputStream buf = new ByteArrayOutputStream();
                int n;
                while ((n = in.read(chunk)) > 0) {
                    total += n;
                    if (total > MAX_UNZIPPED_BYTES) throw new IOException("Archive expands past " + MAX_UNZIPPED_BYTES + " bytes");
                    buf.write(chunk, 0, n);
                }
                out.addAll(fromFile(e.getName(), buf.toByteArray()));
            }
        }
        return out;
    }

    /** Parses one file if it is a test report; anything else (HTML report, trace, config) yields nothing. */
    public static List<CaseResult> fromFile(String name, byte[] bytes) {
        String head = new String(bytes, 0, Math.min(bytes.length, 8192), StandardCharsets.UTF_8);
        try {
            if (name.toLowerCase().endsWith(".xml") && (head.contains("<testsuite") || head.contains("<testcase"))) {
                return JUnitXmlParser.parse(bytes);
            }
            if (name.toLowerCase().endsWith(".json") && head.contains("\"suites\"")
                    && (head.contains("\"config\"") || head.contains("\"specs\""))) {
                return PlaywrightJsonParser.parse(bytes);
            }
        } catch (ReportParseException ex) {
            log.warn("Skipping {}: {}", name, ex.getMessage());
        }
        return List.of();
    }
}
