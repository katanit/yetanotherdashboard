package com.example.qadashboard.collector;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * A stand-in for Jira backed by a JSON file (JIRA_MOCK_FILE), for trying triage without a Jira instance.
 * The file is a list of {"key", "summary", "status", "description"}; it is read on every call, so edits apply
 * to the next collection or upload. Bugs the dashboard files are appended to it.
 */
public class MockJira implements IssueTracker {

    /** Statuses treated as Done when an issue has no explicit "done" field. */
    static final Set<String> DONE_STATUSES = Set.of("done", "closed", "resolved");
    public static final String BROWSE_PATH = "/mock-jira";

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final Path file;
    private final String project;

    public MockJira(Path file, String project) {
        this.file = file;
        this.project = project;
        try {
            if (Files.notExists(file)) {
                if (file.getParent() != null) Files.createDirectories(file.getParent());
                Files.writeString(file, "[]\n");
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Could not create JIRA_MOCK_FILE " + file, e);
        }
    }

    @Override
    public synchronized List<JiraIssue> search(String jql) {
        return all();
    }

    @Override
    public synchronized List<JiraIssue> findByKeys(Collection<String> keys) {
        return all().stream().filter(i -> keys.contains(i.key())).toList();
    }

    @Override
    public synchronized JiraIssue createBug(String summary, String description) {
        ArrayNode root = read();
        int next = 1;
        for (JsonNode n : root) {
            String key = n.path("key").asText("");
            if (key.startsWith(project + "-")) {
                try {
                    next = Math.max(next, Integer.parseInt(key.substring(project.length() + 1)) + 1);
                } catch (NumberFormatException ignored) {
                    // a hand-written key such as QA-x; doesn't take part in numbering
                }
            }
        }
        ObjectNode issue = root.addObject();
        issue.put("key", project + "-" + next);
        issue.put("summary", summary);
        issue.put("status", "To Do");
        issue.put("description", description);
        write(root);
        return toIssue(issue);
    }

    @Override
    public String browseUrl() { return BROWSE_PATH; }

    /** The raw entry for one key, description included, for the browse page. */
    public synchronized Optional<JsonNode> find(String key) {
        for (JsonNode n : read()) if (key.equals(n.path("key").asText())) return Optional.of(n);
        return Optional.empty();
    }

    public Path file() { return file; }

    private List<JiraIssue> all() {
        List<JiraIssue> out = new ArrayList<>();
        for (JsonNode n : read()) if (n.hasNonNull("key")) out.add(toIssue(n));
        return out;
    }

    static JiraIssue toIssue(JsonNode n) {
        String status = n.path("status").asText("To Do");
        boolean done = n.has("done") ? n.path("done").asBoolean() : DONE_STATUSES.contains(status.toLowerCase());
        return new JiraIssue(n.path("key").asText(), n.path("summary").asText(""), status, done);
    }

    private ArrayNode read() {
        try {
            JsonNode root = MAPPER.readTree(file.toFile());
            if (root == null || root.isMissingNode()) return MAPPER.createArrayNode();
            if (!root.isArray()) throw new IllegalStateException("JIRA_MOCK_FILE " + file + " must hold a JSON array of issues");
            return (ArrayNode) root;
        } catch (IOException e) {
            throw new IllegalStateException("Could not read JIRA_MOCK_FILE " + file + ": " + e.getMessage(), e);
        }
    }

    private void write(ArrayNode root) {
        try {
            MAPPER.writerWithDefaultPrettyPrinter().writeValue(file.toFile(), root);
        } catch (IOException e) {
            throw new IllegalStateException("Could not write JIRA_MOCK_FILE " + file + ": " + e.getMessage(), e);
        }
    }
}
