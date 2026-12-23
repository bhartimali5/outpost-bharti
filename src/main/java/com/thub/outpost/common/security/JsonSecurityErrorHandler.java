package com.thub.outpost.common.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

/**
 * Writes the 401 and 403 responses that Spring Security produces itself, in the same ProblemDetail shape as every
 * other API error.
 *
 * Why this is needed: these errors are raised by the security filters, BEFORE the request reaches any controller,
 * so GlobalExceptionHandler (which only sees controller exceptions) never gets them. Without this class an
 * anonymous call would get an empty 403 body (the OP-005 gap).
 *
 * <ul>
 *   <li>401 UNAUTHENTICATED: no valid token for a protected endpoint. Includes "WWW-Authenticate: Bearer"
 *       (RFC 6750) so clients know a bearer token is expected.</li>
 *   <li>403 ACCESS_DENIED: a valid token, but not allowed (e.g. a founder calling an admin endpoint, OP-027).</li>
 * </ul>
 */
@Component
public class JsonSecurityErrorHandler implements AuthenticationEntryPoint, AccessDeniedHandler {

    private final ObjectMapper json;

    public JsonSecurityErrorHandler(ObjectMapper json) {
        this.json = json;
    }

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response, AuthenticationException e)
            throws IOException {
        response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        write(request, response, HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED",
                "Authentication is required or the credentials are invalid");
    }

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response, AccessDeniedException e)
            throws IOException {
        write(request, response, HttpStatus.FORBIDDEN, "ACCESS_DENIED", "You do not have permission to do this");
    }

    /** Writes any ProblemDetail error from inside a security filter (also used by OnboardingGateFilter). */
    public void write(HttpServletRequest request, HttpServletResponse response, HttpStatus status, String code,
            String detail) throws IOException {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(status.getReasonPhrase());
        problem.setInstance(URI.create(request.getRequestURI()));
        problem.setProperty("code", code);
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        json.writeValue(response.getOutputStream(), problem);
    }
}
