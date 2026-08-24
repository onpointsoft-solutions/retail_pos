package com.retailpos.service;

import com.google.gson.*;
import com.google.gson.reflect.TypeToken;
import com.retailpos.model.ReportTemplate;
import com.retailpos.util.AppPaths;

import java.io.*;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * Manages report templates:
 * - Always exposes the 3 built-in read-only templates (Classic, Executive, Minimal).
 * - Persists user-created / user-cloned templates as JSON in the app data directory.
 * - Thread-safe singleton.
 */
public class ReportTemplateManager {

    private static ReportTemplateManager instance;

    private static final String FILE_NAME = "report_templates.json";
    private final Gson gson = new GsonBuilder().setPrettyPrinting().create();

    /** In-memory list of user templates (does NOT include built-ins). */
    private final List<ReportTemplate> userTemplates = new ArrayList<>();

    private ReportTemplateManager() {
        loadFromDisk();
    }

    public static synchronized ReportTemplateManager getInstance() {
        if (instance == null) instance = new ReportTemplateManager();
        return instance;
    }

    // ── Public API ────────────────────────────────────────────────────────────

    /**
     * Returns all templates in display order:
     * built-ins first (Classic, Executive, Minimal), then user templates sorted by name.
     */
    public List<ReportTemplate> getAll() {
        List<ReportTemplate> all = new ArrayList<>();
        all.add(ReportTemplate.classic());
        all.add(ReportTemplate.executive());
        all.add(ReportTemplate.minimal());
        List<ReportTemplate> sorted = new ArrayList<>(userTemplates);
        sorted.sort(Comparator.comparing(ReportTemplate::getName, String.CASE_INSENSITIVE_ORDER));
        all.addAll(sorted);
        return Collections.unmodifiableList(all);
    }

    /** Returns the template with the given id, or Classic if not found. */
    public ReportTemplate findById(String id) {
        if (id == null) return ReportTemplate.classic();
        // Check built-ins first
        if ("builtin-classic".equals(id))    return ReportTemplate.classic();
        if ("builtin-executive".equals(id))  return ReportTemplate.executive();
        if ("builtin-minimal".equals(id))    return ReportTemplate.minimal();
        return userTemplates.stream()
            .filter(t -> id.equals(t.getId()))
            .findFirst()
            .orElse(ReportTemplate.classic());
    }

    /**
     * Saves (add or update) a user template.
     * Built-in templates cannot be saved — clone them first.
     *
     * @throws IllegalArgumentException if the template is marked built-in.
     */
    public void save(ReportTemplate template) {
        if (template.isBuiltIn()) {
            throw new IllegalArgumentException(
                "Built-in template '" + template.getName() + "' cannot be modified. Clone it first.");
        }
        if (template.getId() == null || template.getId().isBlank()) {
            template.setId(UUID.randomUUID().toString());
        }
        if (template.getCreatedAt() == null || template.getCreatedAt().isBlank()) {
            template.setCreatedAt(java.time.LocalDateTime.now().toString());
        }
        // Replace existing or add new
        userTemplates.removeIf(t -> t.getId().equals(template.getId()));
        userTemplates.add(template);
        saveToDisk();
    }

    /**
     * Deletes a user template by id.
     * Built-in templates cannot be deleted.
     *
     * @return true if a template was removed.
     */
    public boolean delete(String id) {
        if (id != null && id.startsWith("builtin-")) return false;
        boolean removed = userTemplates.removeIf(t -> t.getId().equals(id));
        if (removed) saveToDisk();
        return removed;
    }

    // ── Persistence ───────────────────────────────────────────────────────────

    private Path templateFile() {
        try {
            return AppPaths.dataDirectory().resolve(FILE_NAME);
        } catch (Exception e) {
            // Fallback to working directory
            return Paths.get(FILE_NAME);
        }
    }

    private void loadFromDisk() {
        Path file = templateFile();
        if (!Files.exists(file)) return;
        try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            Type listType = new TypeToken<List<ReportTemplate>>(){}.getType();
            List<ReportTemplate> loaded = gson.fromJson(r, listType);
            if (loaded != null) {
                userTemplates.clear();
                // Filter out any accidentally serialised built-ins
                loaded.stream()
                    .filter(t -> !t.isBuiltIn())
                    .forEach(userTemplates::add);
            }
        } catch (Exception e) {
            System.err.println("[ReportTemplateManager] Failed to load templates: " + e.getMessage());
        }
    }

    private void saveToDisk() {
        Path file = templateFile();
        try {
            Files.createDirectories(file.getParent());
            try (Writer w = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                gson.toJson(userTemplates, w);
            }
        } catch (Exception e) {
            System.err.println("[ReportTemplateManager] Failed to save templates: " + e.getMessage());
        }
    }
}
