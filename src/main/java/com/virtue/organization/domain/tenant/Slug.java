package com.virtue.organization.domain.tenant;

import com.virtue.organization.api.error.ApiException;
import com.virtue.organization.api.error.ErrorTypes;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;

/**
 * A tenant's short code: what a staff member types at sign-in to say which gym
 * they belong to (spec FR-002a, clarification C2).
 *
 * <p>It exists because email is unique only <em>within</em> a gym — the same
 * person may legitimately be registered at two — so email alone cannot identify
 * which gym is signing in.
 *
 * <p>Stored as given but compared without case, so {@code NorthGym} and
 * {@code northgym} cannot both exist (spec FR-002c). The uniqueness itself is a
 * unique index on {@code lower(slug)}; this type only guards the shape.
 */
public record Slug(String value) {

    private static final Pattern VALID = Pattern.compile("^[a-zA-Z0-9][a-zA-Z0-9-]{1,38}[a-zA-Z0-9]$");

    public Slug {
        if (value == null || !VALID.matcher(value).matches()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorTypes.VALIDATION_FAILED,
                    "Invalid short code",
                    "A short code is 3 to 40 characters of letters, digits and hyphens, "
                            + "starting and ending with a letter or digit.");
        }
    }

    /** The comparison form. Matches the {@code lower(slug)} index. */
    public String normalised() {
        return value.toLowerCase(java.util.Locale.ROOT);
    }

    @Override
    public String toString() {
        return value;
    }
}
