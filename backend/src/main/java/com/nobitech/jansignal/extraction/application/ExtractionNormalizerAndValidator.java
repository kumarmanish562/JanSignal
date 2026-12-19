package com.nobitech.jansignal.extraction.application;

import com.nobitech.jansignal.announcement.domain.AnnouncementCategory;
import com.nobitech.jansignal.announcement.domain.AnnouncementPriority;
import com.nobitech.jansignal.extraction.domain.ExtractedAnnouncementDraft;
import com.nobitech.jansignal.extraction.domain.ExtractionResult;
import com.nobitech.jansignal.venue.domain.DomainType;
import software.amazon.awssdk.protocols.jsoncore.JsonNode;
import software.amazon.awssdk.protocols.jsoncore.JsonNodeParser;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class ExtractionNormalizerAndValidator {

    public static final Set<DomainType> SUPPORTED_DOMAINS = Set.of(
            DomainType.RAILWAY,
            DomainType.AIRPORT,
            DomainType.HOSPITAL,
            DomainType.UNIVERSITY,
            DomainType.WEDDING,
            DomainType.FESTIVAL
    );

    private static final JsonNodeParser JSON_PARSER = JsonNodeParser.create();
    private static final Pattern MULTI_SPACE = Pattern.compile("\\s+");
    private static final Pattern COMMA_NUMBER = Pattern.compile("^\\d{1,3}(,\\d{3})+$");
    private static final Pattern TRAIN_DIGITS = Pattern.compile("^\\d{3,6}$");
    private static final Pattern LOCATION_WORD_NUMBER = Pattern.compile(
            "(?i)\\b(platform|gate|room|hall|stage)\\s+(?:number\\s+)?(zero|one|two|three|four|five|six|seven|eight|nine|ten|\\d+[A-Za-z]?)\\b");
    private static final Pattern CHANGE_CUE = Pattern.compile(
            "(?i)\\b(change|changed|changing|instead|moved|moving|shifted|shifting|revised|updated|new\\s+platform|new\\s+gate|now\\s+at|now\\s+arrive|now\\s+arriving|now\\s+depart|now\\s+departing)\\b");
    private static final Set<AnnouncementCategory> LOCATION_CRITICAL_CATEGORIES = Set.of(
            AnnouncementCategory.PLATFORM_CHANGE,
            AnnouncementCategory.GATE_CHANGE,
            AnnouncementCategory.QUEUE_UPDATE);

    private static final Map<String, String> WORD_TO_DIGIT = Map.ofEntries(
            Map.entry("zero", "0"),
            Map.entry("one", "1"),
            Map.entry("two", "2"),
            Map.entry("three", "3"),
            Map.entry("four", "4"),
            Map.entry("five", "5"),
            Map.entry("six", "6"),
            Map.entry("seven", "7"),
            Map.entry("eight", "8"),
            Map.entry("nine", "9"),
            Map.entry("ten", "10")
    );

    private static final int MAX_TITLE_LENGTH = 120;
    private static final int MAX_MESSAGE_LENGTH = 1000;
    private static final int MAX_LOCATION_LENGTH = 120;
    private static final int MAX_SUBJECT_ID_LENGTH = 64;
    private static final int MAX_REQUIRED_ACTION_LENGTH = 240;

    private ExtractionNormalizerAndValidator() {
    }

    public static DomainType parseSupportedDomain(String domain) {
        if (domain == null || domain.isBlank()) {
            throw new IllegalArgumentException("domain is required.");
        }
        DomainType parsed;
        try {
            parsed = DomainType.valueOf(domain.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException(
                    "Unsupported domain. Supported domains: RAILWAY, AIRPORT, HOSPITAL, UNIVERSITY, WEDDING, FESTIVAL.");
        }
        if (!SUPPORTED_DOMAINS.contains(parsed)) {
            throw new IllegalArgumentException(
                    "Unsupported domain. Supported domains: RAILWAY, AIRPORT, HOSPITAL, UNIVERSITY, WEDDING, FESTIVAL.");
        }
        return parsed;
    }

    public static ExtractionResult parseAndValidate(
            String rawModelOutput,
            String sourceText,
            String sourceType,
            String transcriptionId,
            String modelId,
            DomainType requestedDomain) {
        List<String> errors = new ArrayList<>();
        List<String> warnings = new ArrayList<>();

        String cleaned = stripCodeFence(rawModelOutput);
        JsonNode root;
        try {
            root = JSON_PARSER.parse(cleaned);
            if (!root.isObject()) {
                errors.add("Model output must be a JSON object.");
                return invalidResult(sourceText, sourceType, transcriptionId, modelId, requestedDomain, errors, warnings);
            }
        } catch (RuntimeException ex) {
            errors.add("Malformed JSON returned by extraction model.");
            return invalidResult(sourceText, sourceType, transcriptionId, modelId, requestedDomain, errors, warnings);
        }

        String rawDomain = textField(root, "domain");
        String domain = requestedDomain.name();
        if (rawDomain != null && !rawDomain.equalsIgnoreCase(domain)) {
            warnings.add("Model returned domain '" + rawDomain + "' which differs from requested domain '" + domain + "'.");
        }

        String subjectType = normalizeUpper(textField(root, "subjectType"));
        String subjectIdentifier = normalizeSubjectIdentifier(requestedDomain, textField(root, "subjectIdentifier"));
        String rawCategory = normalizeUpper(textField(root, "category"));
        String rawPriority = normalizeUpper(textField(root, "priority"));
        String title = normalizeWhitespace(textField(root, "title"));
        String message = normalizeWhitespace(textField(root, "message"));
        if (message == null || message.isBlank()) {
            message = normalizeWhitespace(sourceText);
        }
        String location = normalizeLocation(textField(root, "location"));
        if ((location == null || location.isBlank()) && sourceText != null && !sourceText.isBlank()) {
            Matcher locMatcher = LOCATION_WORD_NUMBER.matcher(sourceText);
            if (locMatcher.find()) {
                location = normalizeLocation(locMatcher.group(0));
                warnings.add("location was omitted by extraction and recovered from source text as '" + location + "' for operator review.");
            }
        }
        String scheduledTime = normalizeWhitespace(textField(root, "scheduledTime"));
        String requiredAction = normalizeWhitespace(textField(root, "requiredAction"));
        String sourceLanguage = normalizeWhitespace(textField(root, "sourceLanguage"));
        List<String> missingFields = stringArrayField(root, "missingFields");
        List<String> ambiguousFields = stringArrayField(root, "ambiguousFields");

        // Validate category enum strictly
        String category = null;
        if (rawCategory == null || rawCategory.isBlank()) {
            errors.add("category is required.");
        } else {
            try {
                category = AnnouncementCategory.valueOf(rawCategory).name();
            } catch (IllegalArgumentException ex) {
                errors.add("Invalid announcement category: " + rawCategory);
            }
        }

        // Validate priority enum strictly (default warning if omitted)
        String priority = null;
        if (rawPriority == null || rawPriority.isBlank()) {
            priority = AnnouncementPriority.NORMAL.name();
            warnings.add("priority was not provided by extraction; defaulted to NORMAL for operator review.");
        } else {
            try {
                priority = AnnouncementPriority.valueOf(rawPriority).name();
            } catch (IllegalArgumentException ex) {
                errors.add("Invalid announcement priority: " + rawPriority);
            }
        }

        // Validate required fields & lengths
        if (title == null || title.isBlank()) {
            errors.add("title is required.");
        } else if (title.length() > MAX_TITLE_LENGTH) {
            errors.add("title exceeds maximum length of " + MAX_TITLE_LENGTH + ".");
        }

        if (message == null || message.isBlank()) {
            errors.add("message is required.");
        } else if (message.length() > MAX_MESSAGE_LENGTH) {
            errors.add("message exceeds maximum length of " + MAX_MESSAGE_LENGTH + ".");
        }

        if (subjectType == null || subjectType.isBlank()) {
            errors.add("subjectType is required.");
        } else if (!"GENERAL".equals(subjectType)) {
            if (subjectIdentifier == null || subjectIdentifier.isBlank()) {
                errors.add("subjectIdentifier is required for non-GENERAL subjectType: " + subjectType);
            } else if (subjectIdentifier.length() > MAX_SUBJECT_ID_LENGTH) {
                errors.add("subjectIdentifier exceeds maximum length of " + MAX_SUBJECT_ID_LENGTH + ".");
            }
        }

        // Guard against misclassifying routine initial arrivals as PLATFORM_CHANGE / GATE_CHANGE
        if (category != null && sourceText != null && !sourceText.isBlank()) {
            boolean isChangeCategory = "PLATFORM_CHANGE".equals(category) || "GATE_CHANGE".equals(category);
            if (isChangeCategory && !CHANGE_CUE.matcher(sourceText).find()) {
                warnings.add("category '" + category + "' has no explicit change/move cue in source text; normalized to GENERAL for operator review.");
                category = AnnouncementCategory.GENERAL.name();
            }
        }

        if (location == null || location.isBlank()) {
            boolean locationRequired = false;
            if (category != null) {
                try {
                    locationRequired = LOCATION_CRITICAL_CATEGORIES.contains(AnnouncementCategory.valueOf(category));
                } catch (IllegalArgumentException ignored) {
                    locationRequired = false;
                }
            }
            if (locationRequired) {
                errors.add("location is required for category " + category + ".");
            } else {
                warnings.add("location is missing; operator should verify before publishing.");
            }
        } else if (location.length() > MAX_LOCATION_LENGTH) {
            errors.add("location exceeds maximum length of " + MAX_LOCATION_LENGTH + ".");
        }

        if (requiredAction != null && requiredAction.length() > MAX_REQUIRED_ACTION_LENGTH) {
            errors.add("requiredAction exceeds maximum length of " + MAX_REQUIRED_ACTION_LENGTH + ".");
        }

        if (scheduledTime == null || scheduledTime.isBlank()) {
            warnings.add("scheduledTime is not present in source announcement and was not invented.");
        }

        if (!missingFields.isEmpty()) {
            warnings.add("Missing fields reported: " + String.join(", ", missingFields));
        }
        if (!ambiguousFields.isEmpty()) {
            warnings.add("Ambiguous fields reported: " + String.join(", ", ambiguousFields));
        }

        ExtractedAnnouncementDraft draft = new ExtractedAnnouncementDraft(
                domain, subjectType, subjectIdentifier, category, title, message,
                location, scheduledTime, priority, requiredAction, sourceLanguage,
                missingFields, ambiguousFields);

        boolean eligible = errors.isEmpty();
        return new ExtractionResult(
                draft, sourceText, sourceType, transcriptionId, modelId,
                errors, warnings, true, eligible);
    }

    public static String normalizeSubjectIdentifier(DomainType domain, String value) {
        String normalized = normalizeWhitespace(value);
        if (normalized == null) {
            return null;
        }
        if (domain == DomainType.RAILWAY && COMMA_NUMBER.matcher(normalized).matches()) {
            String withoutCommas = normalized.replace(",", "");
            if (TRAIN_DIGITS.matcher(withoutCommas).matches()) {
                return withoutCommas;
            }
        }
        return normalized;
    }

    public static String normalizeLocation(String value) {
        String normalized = normalizeWhitespace(value);
        if (normalized == null) {
            return null;
        }
        Matcher matcher = LOCATION_WORD_NUMBER.matcher(normalized);
        if (matcher.find()) {
            String noun = capitalize(matcher.group(1));
            String rawNum = matcher.group(2).toLowerCase(Locale.ROOT);
            String num = WORD_TO_DIGIT.getOrDefault(rawNum, matcher.group(2).toUpperCase(Locale.ROOT));
            return matcher.replaceFirst(Matcher.quoteReplacement(noun + " " + num));
        }
        return normalized;
    }

    public static String normalizeWhitespace(String value) {
        if (value == null) {
            return null;
        }
        String collapsed = MULTI_SPACE.matcher(value.trim()).replaceAll(" ");
        return collapsed.isEmpty() ? null : collapsed;
    }

    private static String normalizeUpper(String value) {
        String normalized = normalizeWhitespace(value);
        return normalized == null ? null : normalized.toUpperCase(Locale.ROOT);
    }

    private static String capitalize(String value) {
        if (value == null || value.isEmpty()) {
            return value;
        }
        String lower = value.toLowerCase(Locale.ROOT);
        return Character.toUpperCase(lower.charAt(0)) + lower.substring(1);
    }

    private static String stripCodeFence(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        if (trimmed.startsWith("```")) {
            int firstNewline = trimmed.indexOf('\n');
            if (firstNewline > 0) {
                trimmed = trimmed.substring(firstNewline + 1);
            }
            if (trimmed.endsWith("```")) {
                trimmed = trimmed.substring(0, trimmed.length() - 3);
            }
        }
        return trimmed.trim();
    }

    private static String textField(JsonNode object, String fieldName) {
        return object.field(fieldName)
                .filter(JsonNode::isString)
                .map(JsonNode::asString)
                .orElse(null);
    }

    private static List<String> stringArrayField(JsonNode object, String fieldName) {
        return object.field(fieldName)
                .filter(JsonNode::isArray)
                .map(node -> {
                    List<String> list = new ArrayList<>();
                    for (JsonNode item : node.asArray()) {
                        if (item.isString()) {
                            String v = normalizeWhitespace(item.asString());
                            if (v != null) {
                                list.add(v);
                            }
                        }
                    }
                    return list;
                })
                .orElse(List.of());
    }

    private static ExtractionResult invalidResult(
            String sourceText, String sourceType, String transcriptionId, String modelId,
            DomainType requestedDomain, List<String> errors, List<String> warnings) {
        ExtractedAnnouncementDraft empty = new ExtractedAnnouncementDraft(
                requestedDomain.name(), null, null, null, null, sourceText,
                null, null, null, null, null, List.of(), List.of());
        return new ExtractionResult(empty, sourceText, sourceType, transcriptionId, modelId, errors, warnings, true, false);
    }
}
