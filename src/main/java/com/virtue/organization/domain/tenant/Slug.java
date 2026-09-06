package com.virtue.organization.domain.tenant;

import com.virtue.organization.api.error.ApiException;
import com.virtue.organization.api.error.ErrorTypes;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;

/**
 * A tenant's short code, typed at sign-in to say which gym is signing in.
 *
 * <p>Needed because email is unique only within a gym, so the same person may be
 * registered at two and email alone cannot identify which.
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

    public String normalised() {
        return value.toLowerCase(Locale.ROOT);
    }

    @Override
    public String toString() {
        return value;
    }
}
