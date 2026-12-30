package com.cartgenie.service;

import com.cartgenie.config.AdminProperties;
import com.cartgenie.config.ManagerProperties;
import com.cartgenie.config.ShopDefaults;
import com.cartgenie.dto.AgentTokenResponse;
import com.cartgenie.dto.AuthResponse;
import com.cartgenie.dto.LoginRequest;
import com.cartgenie.dto.RefreshTokenRequest;
import com.cartgenie.dto.RegisterRequest;
import com.cartgenie.dto.UserResponse;
import com.cartgenie.entity.Account;
import com.cartgenie.entity.AccountKind;
import com.cartgenie.entity.LedgerReason;
import com.cartgenie.entity.RefreshToken;
import com.cartgenie.entity.Role;
import com.cartgenie.entity.User;
import com.cartgenie.exception.EmailAlreadyExistsException;
import com.cartgenie.exception.ForbiddenException;
import com.cartgenie.exception.InvalidRefreshTokenException;
import com.cartgenie.repository.AccountRepository;
import com.cartgenie.repository.RefreshTokenRepository;
import com.cartgenie.repository.UserRepository;
import com.cartgenie.security.CartGenieUserDetails;
import com.cartgenie.security.CurrentUser;
import com.cartgenie.security.JwtService;
import com.cartgenie.security.KeysMatch;
import java.time.Instant;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Handles signup, login, token refresh and logout, and creates the local staff users. */
@Service
public class AuthService {

    private final UserRepository userRepository;
    private final AccountRepository accountRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final LedgerService ledgerService;
    private final AuditService auditService;
    private final CurrentUser currentUser;
    private final AdminProperties adminProperties;
    private final ManagerProperties managerProperties;
    private final RefundPolicyService refundPolicyService;
    private final String exchangeKey;

    public AuthService(
            UserRepository userRepository,
            AccountRepository accountRepository,
            RefreshTokenRepository refreshTokenRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            LedgerService ledgerService,
            AuditService auditService,
            CurrentUser currentUser,
            AdminProperties adminProperties,
            ManagerProperties managerProperties,
            RefundPolicyService refundPolicyService,
            @Value("${app.agent-exchange.key:}") String exchangeKey
    ) {
        this.userRepository = userRepository;
        this.accountRepository = accountRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.ledgerService = ledgerService;
        this.auditService = auditService;
        this.currentUser = currentUser;
        this.adminProperties = adminProperties;
        this.managerProperties = managerProperties;
        this.refundPolicyService = refundPolicyService;
        this.exchangeKey = exchangeKey == null ? "" : exchangeKey.trim();
    }

    /**
     * Creates a customer with a funded wallet and signs them in.
     *
     * @param request signup details
     * @return tokens and profile
     * @throws EmailAlreadyExistsException if the email is taken
     * @throws com.cartgenie.exception.InsufficientBalanceException if the opening float has run out
     * @throws IllegalStateException if the opening float account was not seeded
     */
    @Transactional
    public AuthResponse register(RegisterRequest request) {
        User user = createFundedUser(
                normalizeEmail(request.email()),
                request.password(),
                request.name().trim(),
                Role.CUSTOMER
        );
        return issueTokens(user);
    }

    /**
     * Checks the password and issues new tokens. Tokens from other logins stay valid.
     *
     * @param request login details
     * @return tokens and profile
     * @throws BadCredentialsException if the email or password is wrong
     */
    @Transactional
    public AuthResponse login(LoginRequest request) {
        String email = normalizeEmail(request.email());
        User user = userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new BadCredentialsException("Invalid email or password"));
        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new BadCredentialsException("Invalid email or password");
        }
        return issueTokens(user);
    }

    /**
     * Swaps a refresh token for a new pair. The old token stops working, and the new access token
     * carries the user's current role.
     *
     * @param request refresh token to swap
     * @return new tokens and profile
     * @throws InvalidRefreshTokenException if the token is unknown, already used or expired
     */
    // Without noRollbackFor, the exception below would undo the delete of an expired token.
    @Transactional(noRollbackFor = InvalidRefreshTokenException.class)
    public AuthResponse refresh(RefreshTokenRequest request) {
        RefreshToken stored = refreshTokenRepository.findByTokenHashForUpdate(jwtService.hashToken(request.refreshToken()))
                .orElseThrow(InvalidRefreshTokenException::new);

        if (stored.getExpiresAt().isBefore(Instant.now())) {
            refreshTokenRepository.delete(stored);
            throw new InvalidRefreshTokenException();
        }

        User user = stored.getUser();
        refreshTokenRepository.delete(stored);
        // Send the delete now. Hibernate would otherwise insert the new token before deleting the
        // old one.
        refreshTokenRepository.flush();
        return issueTokens(user);
    }

    /**
     * Issues a 5-minute AGENT token for the customer on the login token.
     *
     * <p>The role on the token must be exactly {@code CUSTOMER}. An admin is not a customer for
     * this check, even though the role hierarchy would let an admin pass {@code hasRole('CUSTOMER')}.
     * An AGENT token is refused too, so a stolen one cannot renew itself.
     *
     * @param providedExchangeKey key from {@code X-Agent-Exchange-Key}
     * @return the AGENT token and its expiry
     * @throws ForbiddenException if the role is not CUSTOMER or the exchange key does not match
     * @throws com.cartgenie.exception.AgentRefundsOffException if assistant refunds are switched off
     */
    @Transactional(readOnly = true)
    public AgentTokenResponse issueAgentToken(String providedExchangeKey) {
        CartGenieUserDetails details = currentUser.requireDetails();
        if (details.getRole() != Role.CUSTOMER) {
            throw new ForbiddenException("Customer role required");
        }
        String provided = providedExchangeKey == null ? "" : providedExchangeKey.trim();
        if (exchangeKey.isEmpty() || provided.isEmpty() || !KeysMatch.keysMatch(provided, exchangeKey)) {
            throw new ForbiddenException("Agent exchange key required");
        }
        refundPolicyService.assertAgentRefundsEnabled();
        String token = jwtService.generateAgentToken(details.getId(), details.getUsername());
        return new AgentTokenResponse(token, jwtService.agentTokenExpiresAt());
    }

    /**
     * Returns the caller's profile, with the role from the access token.
     *
     * @return the caller's profile
     */
    public UserResponse me() {
        CartGenieUserDetails details = currentUser.requireDetails();
        return new UserResponse(details.getId(), details.getUsername(), details.getName(), details.getRole());
    }

    /**
     * Deletes the given refresh token. The access token keeps working until it expires. An unknown
     * token is ignored, so logging out twice is safe.
     *
     * @param request refresh token to delete
     * @throws ForbiddenException if the token belongs to another user
     */
    @Transactional
    public void logout(RefreshTokenRequest request) {
        User actor = currentUser.requireUser();
        RefreshToken stored = refreshTokenRepository.findByTokenHashForUpdate(jwtService.hashToken(request.refreshToken()))
                .orElse(null);
        if (stored == null) {
            return;
        }
        if (!stored.getUser().getId().equals(actor.getId())) {
            throw new ForbiddenException("Refresh token does not belong to the current user");
        }
        refreshTokenRepository.delete(stored);
    }

    /**
     * Creates the configured admin if the email is not registered.
     *
     * @throws IllegalStateException if the admin email or password is not configured
     */
    @Transactional
    public void ensureLocalAdmin() {
        ensureSeededUser(
                adminProperties.email(),
                adminProperties.password(),
                adminProperties.name(),
                Role.ADMIN,
                "CartGenie Admin",
                "app.admin.email and app.admin.password are required"
        );
    }

    /**
     * Creates the configured store manager if the email is not registered.
     *
     * @throws IllegalStateException if the manager email or password is not configured
     */
    @Transactional
    public void ensureLocalManager() {
        ensureSeededUser(
                managerProperties.email(),
                managerProperties.password(),
                managerProperties.name(),
                Role.STORE_MANAGER,
                "CartGenie Manager",
                "app.manager.email and app.manager.password are required"
        );
    }

    private void ensureSeededUser(
            String emailValue,
            String password,
            String nameValue,
            Role role,
            String defaultName,
            String missingMessage
    ) {
        String email = normalizeEmail(emailValue == null ? "" : emailValue);
        if (email.isBlank() || password == null || password.isBlank()) {
            throw new IllegalStateException(missingMessage);
        }
        // Runs on every startup. An existing user keeps their password and role, even if the
        // settings changed.
        if (userRepository.existsByEmailIgnoreCase(email)) {
            return;
        }
        String name = nameValue == null || nameValue.isBlank() ? defaultName : nameValue.trim();
        createFundedUser(email, password, name, role);
    }

    /** Creates a user with an account, moves the signup credit into it and writes an audit row. */
    private User createFundedUser(String email, String rawPassword, String name, Role role) {
        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw new EmailAlreadyExistsException();
        }

        User user = new User();
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(rawPassword));
        user.setName(name);
        user.setRole(role);
        user = userRepository.save(user);

        Account account = new Account();
        account.setKind(AccountKind.CUSTOMER);
        account.setName(name);
        account.setUser(user);
        // Start at zero and fund with a transfer, so the ledger explains the whole balance.
        account.setBalanceCents(0);
        account = accountRepository.save(account);

        Account openingFloat = accountRepository.findByCode(ShopDefaults.OPENING_FLOAT)
                .orElseThrow(() -> new IllegalStateException("Platform account OPENING_FLOAT is not seeded"));
        ledgerService.transfer(
                openingFloat.getId(),
                account.getId(),
                ShopDefaults.SIGNUP_CREDIT_CENTS,
                LedgerReason.SEED,
                null
        );
        auditService.record(user, role, AuditService.REGISTER, "USER", user.getId(), "role=" + role.name());
        return user;
    }

    private AuthResponse issueTokens(User user) {
        String accessToken = jwtService.generateAccessToken(user.getId(), user.getEmail(), user.getRole());
        String refreshToken = jwtService.generateRefreshToken();

        RefreshToken tokenEntity = new RefreshToken();
        tokenEntity.setUser(user);
        tokenEntity.setTokenHash(jwtService.hashToken(refreshToken));
        tokenEntity.setExpiresAt(jwtService.refreshTokenExpiresAt());
        refreshTokenRepository.save(tokenEntity);

        return new AuthResponse(accessToken, refreshToken, UserResponse.from(user));
    }

    private String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
