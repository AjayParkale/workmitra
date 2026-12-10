package com.workmitra.auth.security;

import com.workmitra.auth.exception.ApiException.Error;
import com.workmitra.auth.repository.AccountRepository.Status;
import com.workmitra.auth.service.AccountService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

final class BearerTokenFilter extends OncePerRequestFilter {
    private static final Logger LOG = LoggerFactory.getLogger(BearerTokenFilter.class);

    private final RequestMatcher publicRequests;
    private final JwtTokens tokens;
    private final AccountService accounts;
    private final SecurityErrors errors;

    BearerTokenFilter(RequestMatcher publicRequests, JwtTokens tokens, AccountService accounts, SecurityErrors errors) {
        this.publicRequests = publicRequests;
        this.tokens = tokens;
        this.accounts = accounts;
        this.errors = errors;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return publicRequests.matches(request) || "OPTIONS".equals(request.getMethod());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String authorization = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (authorization == null) {
            chain.doFilter(request, response);
            return;
        }

        if (!authorization.regionMatches(true, 0, "Bearer ", 0, 7)) {
            errors.write(response, Error.UNAUTHORIZED);
            return;
        }
        var subject = tokens.verify(authorization.substring(7));
        if (subject.isEmpty()) {
            errors.write(response, Error.UNAUTHORIZED);
            return;
        }

        try {
            var account = accounts.findIdentity(subject.getAsLong());
            if (account.isEmpty()) {
                errors.write(response, Error.UNAUTHORIZED);
                return;
            }

            var identity = account.get();
            if (identity.status() != Status.ACTIVE) {
                errors.write(response, Error.ACCOUNT_INACTIVE);
                return;
            }

            var authority = new SimpleGrantedAuthority("ROLE_" + identity.role().name());
            var authentication = UsernamePasswordAuthenticationToken.authenticated(identity, null, List.of(authority));
            var context = SecurityContextHolder.createEmptyContext();
            context.setAuthentication(authentication);
            SecurityContextHolder.setContext(context);
        } catch (DataAccessException failure) {
            LOG.error("Could not load authentication account ({})", failure.getClass().getSimpleName());
            errors.write(response, Error.INTERNAL_ERROR);
            return;
        }

        chain.doFilter(request, response);
    }
}
