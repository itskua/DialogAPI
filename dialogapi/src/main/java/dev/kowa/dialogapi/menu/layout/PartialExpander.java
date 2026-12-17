package dev.kowa.dialogapi.menu.layout;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Logger;

/**
 * Loads reusable YAML partials/templates and expands {@code type: include} elements at menu load time.
 * <p>
 * Expansion is purely structural: templates are deep-copied, support {@code {{key}}} /
 * {@code {{key|default}}} parameter substitution, propagate include {@code when} expressions to
 * children that do not define their own, and recursively expand nested {@code children:} /
 * {@code elements:} lists (layout containers, accordions, and repeat blocks).
 */
public final class PartialExpander {

    /** Maximum number of nested include expansions permitted before aborting with an error. */
    public static final int MAX_INCLUDE_DEPTH = 8;

    private PartialExpander() {}

    /**
     * Scans {@code *.yml} files in {@code partialsDir} and loads each file's {@code elements:} list as a
     * reusable template. The template id defaults to the filename without {@code .yml} and can be overridden
     * with a top-level {@code id:} key. Unreadable or malformed files are logged and skipped.
     */
    public static Map<String, List<Map<?, ?>>> loadPartialsDirectory(Path partialsDir, Logger logger) {
        Map<String, List<Map<?, ?>>> out = new LinkedHashMap<>();
        if (partialsDir == null || !Files.isDirectory(partialsDir)) return out;

        List<Path> files = new ArrayList<>();
        try (var stream = Files.list(partialsDir)) {
            stream.filter(Files::isRegularFile)
                .filter(p -> p.getFileName().toString().endsWith(".yml"))
                .sorted()
                .forEach(files::add);
        } catch (Exception ex) {
            warn(logger, "Failed to scan partials directory " + partialsDir, ex);
            return out;
        }

        for (Path file : files) {
            String fileName = file.getFileName().toString();
            String defaultId = fileName.substring(0, fileName.length() - 4);
            try (Reader reader = Files.newBufferedReader(file)) {
                YamlConfiguration cfg = YamlConfiguration.loadConfiguration(reader);
                String rawId = cfg.getString("id", null);
                String id = rawId == null || rawId.isBlank() ? defaultId : rawId.trim();
                if (id.isEmpty()) {
                    warn(logger, "Skipping partial with blank id: " + file, null);
                    continue;
                }
                Object rawElements = normalize(cfg.get("elements"));
                List<Map<?, ?>> elements = toElementList(rawElements, "Partial '" + id + "'");
                out.put(id, elements);
            } catch (Exception ex) {
                warn(logger, "Failed to load partial file " + file, ex);
            }
        }
        return out;
    }

    /**
     * Parses the top-level {@code templates:} section of a menu YAML into local templates.
     * Each entry may either be a list of element maps directly or a mapping containing an
     * {@code elements:} list.
     */
    public static Map<String, List<Map<?, ?>>> parseLocalTemplates(ConfigurationSection templatesSection) {
        Map<String, List<Map<?, ?>>> out = new LinkedHashMap<>();
        if (templatesSection == null) return out;

        for (String rawKey : templatesSection.getKeys(false)) {
            if (rawKey == null) continue;
            String id = rawKey.trim();
            if (id.isEmpty()) continue;
            Object normalized = normalize(templatesSection.get(rawKey));
            if (normalized == null) {
                out.put(id, new ArrayList<>());
            } else if (normalized instanceof List<?>) {
                out.put(id, toElementList(normalized, "Template '" + id + "'"));
            } else if (normalized instanceof Map<?, ?> map) {
                Object rawElements = map.get("elements");
                if (rawElements == null) {
                    throw new IllegalArgumentException(
                        "Template '" + id + "' must be an element list or a mapping with 'elements'");
                }
                out.put(id, toElementList(rawElements, "Template '" + id + "'"));
            } else {
                throw new IllegalArgumentException(
                    "Template '" + id + "' must be an element list or a mapping with 'elements'");
            }
        }
        return out;
    }

    /**
     * Expands all include elements in {@code rawElements} into a flat list of fresh element maps.
     * Local menu templates take precedence over global partials when names collide.
     *
     * @throws IllegalArgumentException if a template is missing or include nesting exceeds {@link #MAX_INCLUDE_DEPTH}
     */
    public static List<Map<?, ?>> expand(List<Map<?, ?>> rawElements,
                                         Map<String, List<Map<?, ?>>> localTemplates,
                                         Map<String, List<Map<?, ?>>> globalPartials) {
        Map<String, List<Map<?, ?>>> local = localTemplates == null ? Collections.emptyMap() : localTemplates;
        Map<String, List<Map<?, ?>>> global = globalPartials == null ? Collections.emptyMap() : globalPartials;
        List<Map<String, Object>> expanded = expandList(rawElements, local, global, 0, null, null);
        return new ArrayList<Map<?, ?>>(expanded);
    }

    // ---- Expansion Internals ----

    private static List<Map<String, Object>> expandList(List<Map<?, ?>> rawList,
                                                        Map<String, List<Map<?, ?>>> localTemplates,
                                                        Map<String, List<Map<?, ?>>> globalPartials,
                                                        int depth,
                                                        Map<String, Object> params,
                                                        String inheritedWhen) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (rawList == null) return out;

        for (Map<?, ?> raw : rawList) {
            if (raw == null) continue;
            Map<String, Object> copied = copyElementFields(raw, params);
            String ownWhen = blankToNull(copied.get("when"));
            String effectiveWhen = ownWhen == null ? inheritedWhen : ownWhen;
            String type = lowerTrim(str(copied, "type", "sprite"));
            if (type.isEmpty()) type = "sprite";

            if ("include".equals(type)) {
                if (depth >= MAX_INCLUDE_DEPTH) {
                    throw new IllegalArgumentException(
                        "Include nesting depth exceeds max " + MAX_INCLUDE_DEPTH);
                }
                String templateName = firstNonBlank(copied, "template", "partial", "name");
                if (templateName == null) {
                    throw new IllegalArgumentException(
                        "Include element requires 'template', 'partial', or 'name'");
                }
                templateName = templateName.trim();
                List<Map<?, ?>> template = localTemplates.get(templateName);
                if (template == null) template = globalPartials.get(templateName);
                if (template == null) {
                    throw new IllegalArgumentException("Missing template/partial: " + templateName);
                }

                Map<String, Object> innerParams = new LinkedHashMap<>();
                if (params != null) innerParams.putAll(params);
                Object paramsRaw = copied.containsKey("params") ? copied.get("params") : copied.get("with");
                if (paramsRaw instanceof Map<?, ?> pm) {
                    for (Map.Entry<?, ?> entry : pm.entrySet()) {
                        innerParams.put(String.valueOf(entry.getKey()), entry.getValue());
                    }
                }

                List<Map<String, Object>> expanded = expandList(
                    template, localTemplates, globalPartials, depth + 1, innerParams, effectiveWhen);

                int offsetX = readInt(copied.get("offset-x"), 0);
                int offsetY = readInt(copied.get("offset-y"), 0);
                if (offsetX != 0 || offsetY != 0) {
                    for (Map<String, Object> child : expanded) {
                        applyOffset(child, offsetX, offsetY);
                    }
                }
                out.addAll(expanded);
                continue;
            }

            if (ownWhen == null && inheritedWhen != null) {
                copied.put("when", inheritedWhen);
            }
            // Propagate the element's effective when to nested children that lack their own.
            String childInheritedWhen = effectiveWhen;

            Object rawChildren = raw.get("children");
            if (rawChildren instanceof List<?> childList) {
                copied.put("children", expandChildList(
                    childList, localTemplates, globalPartials, depth, params, childInheritedWhen));
            } else if (raw.containsKey("children")) {
                copied.put("children", deepSubstitute(rawChildren, params));
            }

            Object rawElements = raw.get("elements");
            if (rawElements instanceof List<?> elementList) {
                copied.put("elements", expandChildList(
                    elementList, localTemplates, globalPartials, depth, params, childInheritedWhen));
            } else if (raw.containsKey("elements")) {
                copied.put("elements", deepSubstitute(rawElements, params));
            }

            out.add(copied);
        }
        return out;
    }

    private static List<Map<String, Object>> expandChildList(List<?> rawChildren,
                                                             Map<String, List<Map<?, ?>>> localTemplates,
                                                             Map<String, List<Map<?, ?>>> globalPartials,
                                                             int depth,
                                                             Map<String, Object> params,
                                                             String inheritedWhen) {
        List<Map<?, ?>> childMaps = new ArrayList<>(rawChildren.size());
        for (Object rawChild : rawChildren) {
            if (rawChild == null) continue;
            if (rawChild instanceof Map<?, ?> childMap) {
                childMaps.add(childMap);
            } else {
                throw new IllegalArgumentException("Nested element entries must be mappings");
            }
        }
        return expandList(childMaps, localTemplates, globalPartials, depth, params, inheritedWhen);
    }

    private static Map<String, Object> copyElementFields(Map<?, ?> raw, Map<String, Object> params) {
        Map<String, Object> copy = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : raw.entrySet()) {
            String key = String.valueOf(entry.getKey());
            Object value = entry.getValue();
            if (("children".equals(key) || "elements".equals(key)) && value instanceof List<?>) {
                // Child lists are expanded separately so placeholders are substituted exactly once.
                continue;
            }
            copy.put(key, deepSubstitute(value, params));
        }
        return copy;
    }

    private static Object deepSubstitute(Object value, Map<String, Object> params) {
        if (value instanceof String s) {
            return params == null ? s : substituteString(s, params);
        }
        if (value instanceof ConfigurationSection sec) {
            return deepSubstitute(normalize(sec), params);
        }
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> out = new LinkedHashMap<>(map.size());
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                out.put(String.valueOf(entry.getKey()), deepSubstitute(entry.getValue(), params));
            }
            return out;
        }
        if (value instanceof List<?> list) {
            List<Object> out = new ArrayList<>(list.size());
            for (Object item : list) out.add(deepSubstitute(item, params));
            return out;
        }
        return value;
    }

    /**
     * Substitutes {@code {{key}}} and {@code {{key|default}}} tokens in a string without regex.
     * If the entire string is a single placeholder referencing a Number/Boolean parameter, the raw
     * typed value is returned so downstream YAML readers keep numeric/boolean typing.
     */
    private static Object substituteString(String s, Map<String, Object> params) {
        if (params == null || s == null || s.indexOf("{{") < 0) return s;

        if (s.length() >= 4 && s.startsWith("{{") && s.endsWith("}}")) {
            int close = s.indexOf("}}", 2);
            if (close == s.length() - 2 && s.indexOf("{{", 2) < 0) {
                String token = s.substring(2, s.length() - 2);
                ParsedToken parsed = parseToken(token);
                if (!parsed.key().isEmpty() && params.containsKey(parsed.key())) {
                    Object value = params.get(parsed.key());
                    if (value != null) {
                        if (value instanceof Number || value instanceof Boolean) return value;
                        return String.valueOf(value);
                    }
                    return parsed.defaultValue() != null ? parsed.defaultValue() : "";
                }
                if (parsed.defaultValue() != null) return parsed.defaultValue();
                return "";
            }
        }

        StringBuilder sb = new StringBuilder(s.length() + 16);
        int len = s.length();
        int pos = 0;
        while (pos < len) {
            int open = s.indexOf("{{", pos);
            if (open < 0) {
                sb.append(s, pos, len);
                break;
            }
            sb.append(s, pos, open);
            int close = s.indexOf("}}", open + 2);
            if (close < 0) {
                sb.append(s, open, len);
                break;
            }
            ParsedToken parsed = parseToken(s.substring(open + 2, close));
            String replacement = "";
            if (!parsed.key().isEmpty() && params.containsKey(parsed.key())) {
                Object value = params.get(parsed.key());
                if (value != null) replacement = String.valueOf(value);
                else if (parsed.defaultValue() != null) replacement = parsed.defaultValue();
            } else if (parsed.defaultValue() != null) {
                replacement = parsed.defaultValue();
            }
            sb.append(replacement);
            pos = close + 2;
        }
        return sb.toString();
    }

    private record ParsedToken(String key, String defaultValue) {}

    private static ParsedToken parseToken(String token) {
        int bar = token.indexOf('|');
        if (bar < 0) return new ParsedToken(token.trim(), null);
        String key = token.substring(0, bar).trim();
        String def = token.substring(bar + 1).trim();
        return new ParsedToken(key, def);
    }

    private static void applyOffset(Map<String, Object> element, int offsetX, int offsetY) {
        String type = lowerTrim(str(element, "type", ""));
        if ("repeat".equals(type)) {
            if (offsetX != 0) {
                element.put("offset-x", readInt(element.get("offset-x"), 0) + offsetX);
            }
            if (offsetY != 0) {
                element.put("offset-y", readInt(element.get("offset-y"), 0) + offsetY);
            }
            return;
        }
        if (offsetX != 0) element.put("x", addValue(element.get("x"), offsetX));
        if (offsetY != 0) element.put("y", addValue(element.get("y"), offsetY));
    }

    private static Object addValue(Object raw, int delta) {
        if (raw == null) return delta;
        if (raw instanceof Number n) return n.intValue() + delta;
        String s = String.valueOf(raw).trim();
        try {
            return Integer.parseInt(s) + delta;
        } catch (NumberFormatException ignored) {
            return raw;
        }
    }

    private static int readInt(Object raw, int def) {
        if (raw instanceof Number n) return n.intValue();
        if (raw == null) return def;
        String s = String.valueOf(raw).trim();
        if (s.isEmpty()) return def;
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException ignored) {
            try {
                double d = Double.parseDouble(s);
                return Double.isFinite(d) ? (int) d : def;
            } catch (NumberFormatException ignored2) {
                return def;
            }
        }
    }

    private static String firstNonBlank(Map<String, Object> map, String... keys) {
        for (String key : keys) {
            String value = blankToNull(map.get(key));
            if (value != null) return value;
        }
        return null;
    }

    private static String blankToNull(Object raw) {
        if (raw == null) return null;
        String s = String.valueOf(raw);
        return s.isBlank() ? null : s;
    }

    private static String str(Map<?, ?> map, String key, String def) {
        Object value = map == null ? null : map.get(key);
        return value == null ? def : String.valueOf(value);
    }

    private static String lowerTrim(String raw) {
        return raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
    }

    // ---- Configuration Normalization ----

    private static Object normalize(Object value) {
        if (value instanceof ConfigurationSection section) {
            Map<String, Object> map = new LinkedHashMap<>();
            for (String key : section.getKeys(false)) {
                map.put(key, normalize(section.get(key)));
            }
            return map;
        }
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> out = new LinkedHashMap<>(map.size());
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                out.put(String.valueOf(entry.getKey()), normalize(entry.getValue()));
            }
            return out;
        }
        if (value instanceof List<?> list) {
            List<Object> out = new ArrayList<>(list.size());
            for (Object item : list) out.add(normalize(item));
            return out;
        }
        return value;
    }

    private static List<Map<?, ?>> toElementList(Object raw, String context) {
        if (raw == null) return new ArrayList<>();
        if (!(raw instanceof List<?> list)) {
            throw new IllegalArgumentException(context + " elements must be a list of mappings");
        }
        List<Map<?, ?>> out = new ArrayList<>(list.size());
        for (Object entry : list) {
            if (entry == null) continue;
            Object normalized = normalize(entry);
            if (!(normalized instanceof Map<?, ?> map)) {
                throw new IllegalArgumentException(context + " elements must be mappings");
            }
            out.add(map);
        }
        return out;
    }

    private static void warn(Logger logger, String message, Throwable error) {
        if (logger == null) return;
        if (error == null) logger.warning(message);
        else logger.warning(message + ": " + error.getMessage());
    }
}
