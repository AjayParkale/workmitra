package com.workmitra.auth.service;

import com.workmitra.auth.dto.AuthRequests.Login;
import com.workmitra.auth.dto.AuthRequests.Registration;
import com.workmitra.auth.dto.CurrentAccountResponse;
import com.workmitra.auth.dto.CurrentAccountResponse.WorkerProfile;
import com.workmitra.auth.exception.ApiException;
import com.workmitra.auth.exception.ApiException.Error;
import com.workmitra.auth.repository.AccountRepository;
import com.workmitra.auth.repository.AccountRepository.Credentials;
import com.workmitra.auth.repository.AccountRepository.Identity;
import com.workmitra.auth.repository.AccountRepository.Role;
import com.workmitra.auth.repository.AccountRepository.Status;
import java.sql.SQLException;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountService {
    private final AccountRepository accounts;
    private final PasswordEncoder passwords;
    private final String dummyHash;

    public AccountService(AccountRepository accounts, PasswordEncoder passwords) {
        this.accounts = accounts;
        this.passwords = passwords;
        this.dummyHash = passwords.encode(UUID.randomUUID().toString());
    }

    @Transactional
    public Identity registerCustomer(Registration request) {
        return register(request, Role.CUSTOMER);
    }

    @Transactional
    public Identity registerWorker(Registration request) {
        return register(request, Role.WORKER);
    }

    private Identity register(Registration request, Role role) {
        boolean worker = role == Role.WORKER;
        Registration fields = AuthValidation.normalize(request, worker);
        String hash = passwords.encode(fields.password());
        try {
            Identity identity = accounts.createUser(fields.fullName(), fields.email(), fields.phone(), hash, role);
            if (worker) {
                accounts.createWorkerProfile(identity.id(), fields.city(), fields.area());
            }
            return identity;
        } catch (DataIntegrityViolationException failure) {
            if (failure.getMostSpecificCause() instanceof SQLException sql && "23505".equals(sql.getSQLState())) {
                throw new ApiException(Error.ACCOUNT_CONFLICT);
            }
            throw failure;
        }
    }

    public Identity login(Login request) {
        String email = AuthValidation.normalizeEmail(request.email());
        if (!AuthValidation.validEmail(email) || !AuthValidation.validPassword(request.password())) {
            throw new ApiException(Error.INVALID_CREDENTIALS);
        }

        var credentials = accounts.findCredentials(email);
        String hash = credentials.map(Credentials::passwordHash).orElse(dummyHash);
        boolean matches = passwords.matches(request.password(), hash);
        if (!matches || credentials.isEmpty()) {
            throw new ApiException(Error.INVALID_CREDENTIALS);
        }

        Identity identity = credentials.get().identity();
        requireActive(identity);
        return identity;
    }

    public Optional<Identity> findIdentity(long userId) {
        return accounts.findIdentity(userId);
    }

    public CurrentAccountResponse currentAccount(long userId) {
        var account = accounts.findAccount(userId).orElseThrow(() -> new ApiException(Error.UNAUTHORIZED));
        var identity = account.identity();
        requireActive(identity);

        WorkerProfile workerProfile = null;
        if (identity.role() == Role.WORKER) {
            var profile = account.profile();
            if (profile == null) {
                throw new IllegalStateException("Worker account is missing its profile");
            }
            workerProfile = new WorkerProfile(profile.city(), profile.area(), profile.verificationStatus());
        }
        return new CurrentAccountResponse(Long.toString(identity.id()), account.fullName(), account.email(),
                account.phone(), identity.role().name(), identity.status().name(), workerProfile);
    }

    private static void requireActive(Identity identity) {
        if (identity.status() != Status.ACTIVE) {
            throw new ApiException(Error.ACCOUNT_INACTIVE);
        }
    }
}
