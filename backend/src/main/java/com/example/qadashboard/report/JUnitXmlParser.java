package com.example.qadashboard.report;

import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;

import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import com.example.qadashboard.collector.CaseResult;
import com.example.qadashboard.model.Status;

/**
 * Reads JUnit XML: Surefire/Failsafe reports from the Spring Boot tests, Gradle reports, and Playwright's
 * "junit" reporter. A test that failed and then passed on rerun (Surefire's flakyFailure) counts as passed.
 */
public final class JUnitXmlParser {

    private JUnitXmlParser() {}

    public static List<CaseResult> parse(byte[] xml) {
        try {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            // Reports come from build machines: no DTDs, no external entities.
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            f.setXIncludeAware(false);
            f.setExpandEntityReferences(false);
            NodeList cases = f.newDocumentBuilder().parse(new ByteArrayInputStream(xml)).getElementsByTagName("testcase");
            List<CaseResult> out = new ArrayList<>(cases.getLength());
            for (int i = 0; i < cases.getLength(); i++) out.add(toCase((Element) cases.item(i)));
            return out;
        } catch (Exception e) {
            throw new ReportParseException("Not a readable JUnit XML report: " + e.getMessage(), e);
        }
    }

    private static CaseResult toCase(Element tc) {
        String className = tc.getAttribute("classname");
        String name = tc.getAttribute("name");
        Status status = Status.PASS;
        String message = null;
        Element failure = child(tc, "failure", "error");
        if (failure != null) {
            status = Status.FAIL;
            message = text(failure);
        } else if (child(tc, "skipped") != null) {
            status = Status.SKIP;
        }

        Set<String> keys = new LinkedHashSet<>(JiraKeys.in(name));
        NodeList props = tc.getElementsByTagName("property");
        for (int i = 0; i < props.getLength(); i++) {
            Element p = (Element) props.item(i);
            keys.addAll(JiraKeys.in(p.getAttribute("value"), p.getTextContent()));
        }

        return CaseResult.junit(className, name, status, message, seconds(tc.getAttribute("time")), keys);
    }

    private static Element child(Element parent, String... names) {
        for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n instanceof Element e) for (String name : names) if (name.equals(e.getTagName())) return e;
        }
        return null;
    }

    private static String text(Element e) {
        String msg = e.getAttribute("message");
        String body = e.getTextContent().strip();
        if (msg.isBlank()) return body;
        return body.isBlank() || body.startsWith(msg) ? (body.isBlank() ? msg : body) : msg + "\n" + body;
    }

    private static Long seconds(String s) {
        try {
            return s == null || s.isBlank() ? null : Math.round(Double.parseDouble(s.replace(",", "")) * 1000);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
