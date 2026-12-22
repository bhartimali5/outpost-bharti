package com.thub.outpost.founder.dto;

import com.fasterxml.jackson.databind.JsonNode;
import com.thub.outpost.common.error.FieldIssue;
import com.thub.outpost.common.error.ValidationException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * PATCH /api/v1/me: the profile fields the founder wants to change, and ONLY those (OP-024).
 *
 * <b>Absent versus null.</b> A normal DTO cannot tell {"city": null} from a body without "city": both give null.
 * PATCH needs the difference ("not sent" means keep it, "null" means clear it), so the controller takes the raw
 * JSON tree and this class reads it field by field: {@code node.has("city")} is the "was it sent?" question. This
 * is JSON Merge Patch (RFC 7386) semantics, kept to the one field that can really be cleared (website).
 *
 * <ul>
 *   <li>A field that is not in the body is left alone. Its value here is null.</li>
 *   <li>The required fields (founderName, startupName, stageId, sectorId, city) can be changed but not removed:
 *       null or blank is a 400.</li>
 *   <li>website is optional: null or blank clears it ({@link #websiteGiven()} is then true and website() is null).</li>
 *   <li>The email is NOT editable here. It is the key every sign-in method is matched on (OP-022), so changing it
 *       would detach the founder from their Google account and could take over another account. It is rejected
 *       like any other field this endpoint does not know (role, onboarded, id, ...).</li>
 * </ul>
 * The database-dependent checks (does the stage exist and is it active) are done by FounderProfileService.
 */
public record ProfilePatch(String founderName, String startupName, String city, boolean websiteGiven, String website,
        UUID stageId, UUID sectorId) {

    private static final Set<String> FIELDS = Set.of(
            "founderName", "startupName", "city", "website", "stageId", "sectorId");
    private static final Pattern HTTP_URL = Pattern.compile("^https?://.+");

    /** @throws ValidationException (400) VALIDATION_FAILED listing every problem at once */
    public static ProfilePatch parse(JsonNode body) {
        List<FieldIssue> issues = new ArrayList<>();
        if (body == null || !body.isObject()) {
            throw new ValidationException("MALFORMED_REQUEST", "Request body must be a JSON object", List.of());
        }
        body.fieldNames().forEachRemaining(name -> {
            if (!FIELDS.contains(name)) {
                issues.add(new FieldIssue(name, "cannot be changed here"));
            }
        });

        String founderName = requiredText(body, "founderName", 255, issues);
        String startupName = requiredText(body, "startupName", 255, issues);
        String city = requiredText(body, "city", 100, issues);
        UUID stageId = requiredUuid(body, "stageId", issues);
        UUID sectorId = requiredUuid(body, "sectorId", issues);

        boolean websiteGiven = body.has("website");
        String website = websiteGiven ? website(body.get("website"), issues) : null;

        if (!issues.isEmpty()) {
            throw new ValidationException("VALIDATION_FAILED", "Validation failed", issues);
        }
        return new ProfilePatch(founderName, startupName, city, websiteGiven, website, stageId, sectorId);
    }

    /** Null when the field was not sent. A sent value must be non-blank text within the limit. */
    private static String requiredText(JsonNode body, String field, int max, List<FieldIssue> issues) {
        if (!body.has(field)) {
            return null;
        }
        JsonNode node = body.get(field);
        if (!node.isTextual() || node.asText().isBlank()) {
            issues.add(new FieldIssue(field, "must be non-blank text (it can be changed but not removed)"));
            return null;
        }
        String text = node.asText().trim();
        if (text.length() > max) {
            issues.add(new FieldIssue(field, "size must be at most " + max));
            return null;
        }
        return text;
    }

    private static UUID requiredUuid(JsonNode body, String field, List<FieldIssue> issues) {
        if (!body.has(field)) {
            return null;
        }
        JsonNode node = body.get(field);
        try {
            if (node.isTextual()) {
                return UUID.fromString(node.asText());
            }
        } catch (IllegalArgumentException e) {
            // falls through to the issue below
        }
        issues.add(new FieldIssue(field, "must be an id from the dropdown list"));
        return null;
    }

    /** null, "" and blank all mean "clear it". Otherwise it must be an http(s) address. */
    private static String website(JsonNode node, List<FieldIssue> issues) {
        if (node.isNull()) {
            return null;
        }
        if (!node.isTextual()) {
            issues.add(new FieldIssue("website", "must be text or null"));
            return null;
        }
        String text = node.asText().trim();
        if (text.isEmpty()) {
            return null;
        }
        if (text.length() > 2048 || !HTTP_URL.matcher(text).matches()) {
            issues.add(new FieldIssue("website", "must be a valid http(s) URL of at most 2048 characters"));
            return null;
        }
        return text;
    }
}
