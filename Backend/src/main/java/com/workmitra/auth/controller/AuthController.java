package com.workmitra.auth.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.workmitra.auth.dto.AuthRequests;
import com.workmitra.auth.dto.CurrentAccountResponse;
import com.workmitra.auth.dto.TokenResponse;
import com.workmitra.auth.repository.AccountRepository.Identity;
import com.workmitra.auth.security.JwtTokens;
import com.workmitra.auth.service.AccountService;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(path = "/api/v1", produces = MediaType.APPLICATION_JSON_VALUE)
class AuthController {
    private final AccountService accounts;
    private final JwtTokens tokens;

    AuthController(AccountService accounts, JwtTokens tokens) {
        this.accounts = accounts;
        this.tokens = tokens;
    }

    @PostMapping(path = "/auth/register/customer", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<TokenResponse> registerCustomer(@RequestBody(required = false) JsonNode body) {
        Identity identity = accounts.registerCustomer(AuthRequests.registration(body, false));
        return tokenResponse(HttpStatus.CREATED, identity);
    }

    @PostMapping(path = "/auth/register/worker", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<TokenResponse> registerWorker(@RequestBody(required = false) JsonNode body) {
        Identity identity = accounts.registerWorker(AuthRequests.registration(body, true));
        return tokenResponse(HttpStatus.CREATED, identity);
    }

    @PostMapping(path = "/auth/login", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<TokenResponse> login(@RequestBody(required = false) JsonNode body) {
        return tokenResponse(HttpStatus.OK, accounts.login(AuthRequests.login(body)));
    }

    @GetMapping("/users/me")
    ResponseEntity<CurrentAccountResponse> currentAccount(@AuthenticationPrincipal Identity identity) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(accounts.currentAccount(identity.id()));
    }

    private ResponseEntity<TokenResponse> tokenResponse(HttpStatus status, Identity identity) {
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore()).body(tokens.issue(identity));
    }
}
