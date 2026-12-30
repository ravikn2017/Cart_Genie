package com.cartgenie.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
import com.cartgenie.entity.LedgerReason;
import com.cartgenie.entity.RefreshToken;
import com.cartgenie.entity.Role;
import com.cartgenie.entity.User;
import com.cartgenie.exception.AgentRefundsOffException;
import com.cartgenie.exception.EmailAlreadyExistsException;
import com.cartgenie.exception.ForbiddenException;
import com.cartgenie.exception.InvalidRefreshTokenException;
import com.cartgenie.repository.AccountRepository;
import com.cartgenie.repository.RefreshTokenRepository;
import com.cartgenie.repository.UserRepository;
import com.cartgenie.security.CartGenieUserDetails;
import com.cartgenie.security.CurrentUser;
import com.cartgenie.security.JwtService;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private JwtService jwtService;

    @Mock
    private LedgerService ledgerService;

    @Mock
    private AuditService auditService;

    @Mock
    private CurrentUser currentUser;

    @Mock
    private RefundPolicyService refundPolicyService;

    private AuthService authService;

    @BeforeEach
    void setUp() {
        authService = new AuthService(
                userRepository,
                accountRepository,
                refreshTokenRepository,
                passwordEncoder,
                jwtService,
                ledgerService,
                auditService,
                currentUser,
                new AdminProperties("admin@cartgenie.local", "admin123", "CartGenie Admin"),
                new ManagerProperties("manager@cartgenie.local", "manager123", "CartGenie Manager"),
                refundPolicyService,
                "exchange-secret"
        );
    }

    @Test
    void registerOpensACustomerAccountAndSeedsFiveHundredDollars() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        UUID floatId = UUID.randomUUID();
        stubNewUser(userId);
        stubNewAccount(accountId);
        stubOpeningFloat(floatId);
        stubIssuedTokens();
        when(userRepository.existsByEmailIgnoreCase("ada@example.com")).thenReturn(false);
        when(passwordEncoder.encode("password123")).thenReturn("hashed");

        AuthResponse response = authService.register(new RegisterRequest(" Ada@Example.com ", "password123", " Ada "));

        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(userCaptor.capture());
        assertEquals("ada@example.com", userCaptor.getValue().getEmail());
        assertEquals("Ada", userCaptor.getValue().getName());
        assertEquals(Role.CUSTOMER, userCaptor.getValue().getRole());
        assertEquals("hashed", userCaptor.getValue().getPasswordHash());

        ArgumentCaptor<Account> accountCaptor = ArgumentCaptor.forClass(Account.class);
        verify(accountRepository).save(accountCaptor.capture());
        assertEquals(0, accountCaptor.getValue().getBalanceCents());
        assertEquals(null, accountCaptor.getValue().getCode());

        verify(ledgerService).transfer(eq(floatId), eq(accountId), eq(50_000L), eq(LedgerReason.SEED), isNull());
        verify(auditService).record(any(User.class), eq(Role.CUSTOMER), eq(AuditService.REGISTER), eq("USER"), eq(userId), eq("role=CUSTOMER"));
        assertEquals("access-token", response.accessToken());
        assertEquals("refresh-token", response.refreshToken());
        assertEquals(userId, response.user().id());
        assertEquals(50_000L, ShopDefaults.SIGNUP_CREDIT_CENTS);
    }

    @Test
    void registerRejectsAnExistingEmail() {
        when(userRepository.existsByEmailIgnoreCase("ada@example.com")).thenReturn(true);

        assertThrows(
                EmailAlreadyExistsException.class,
                () -> authService.register(new RegisterRequest("ada@example.com", "password123", "Ada"))
        );
        verify(userRepository, never()).save(any());
        verify(ledgerService, never()).transfer(any(), any(), eq(50_000L), any(), any());
    }

    @Test
    void loginRejectsAWrongPassword() {
        User user = user("ada@example.com", Role.CUSTOMER);
        when(userRepository.findByEmailIgnoreCase("ada@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("wrong-password", "hashed")).thenReturn(false);

        assertThrows(
                BadCredentialsException.class,
                () -> authService.login(new LoginRequest("ada@example.com", "wrong-password"))
        );
        verify(refreshTokenRepository, never()).save(any());
    }

    @Test
    void refreshDeletesThePresentedTokenAndIssuesANewPair() {
        User user = user("ada@example.com", Role.CUSTOMER);
        RefreshToken stored = new RefreshToken();
        stored.setUser(user);
        stored.setExpiresAt(Instant.now().plusSeconds(3_600));
        when(jwtService.hashToken("old-token")).thenReturn("old-hash");
        when(refreshTokenRepository.findByTokenHashForUpdate("old-hash")).thenReturn(Optional.of(stored));
        stubIssuedTokens();

        AuthResponse response = authService.refresh(new RefreshTokenRequest("old-token"));

        verify(refreshTokenRepository).delete(stored);
        ArgumentCaptor<RefreshToken> saved = ArgumentCaptor.forClass(RefreshToken.class);
        verify(refreshTokenRepository).save(saved.capture());
        assertEquals("refresh-hash", saved.getValue().getTokenHash());
        assertEquals(user, saved.getValue().getUser());
        assertEquals("access-token", response.accessToken());
        assertEquals("refresh-token", response.refreshToken());
    }

    @Test
    void refreshDeletesAnExpiredToken() {
        User user = user("ada@example.com", Role.CUSTOMER);
        RefreshToken stored = new RefreshToken();
        stored.setUser(user);
        stored.setExpiresAt(Instant.now().minusSeconds(5));
        when(jwtService.hashToken("old-token")).thenReturn("old-hash");
        when(refreshTokenRepository.findByTokenHashForUpdate("old-hash")).thenReturn(Optional.of(stored));

        assertThrows(InvalidRefreshTokenException.class, () -> authService.refresh(new RefreshTokenRequest("old-token")));
        verify(refreshTokenRepository).delete(stored);
        verify(refreshTokenRepository, never()).save(any());
    }

    @Test
    void meReturnsTheCallerOnTheToken() {
        UUID id = UUID.randomUUID();
        when(currentUser.requireDetails()).thenReturn(
                new CartGenieUserDetails(id, "manager@cartgenie.local", "hash", "CartGenie Manager", Role.STORE_MANAGER));

        UserResponse response = authService.me();

        assertEquals(id, response.id());
        assertEquals("manager@cartgenie.local", response.email());
        assertEquals("CartGenie Manager", response.name());
        assertEquals(Role.STORE_MANAGER, response.role());
    }

    @Test
    void logoutDeletesOnlyTheCurrentUsersToken() {
        User actor = user("ada@example.com", Role.CUSTOMER);
        RefreshToken stored = new RefreshToken();
        stored.setUser(actor);
        when(currentUser.requireUser()).thenReturn(actor);
        when(jwtService.hashToken("old-token")).thenReturn("old-hash");
        when(refreshTokenRepository.findByTokenHashForUpdate("old-hash")).thenReturn(Optional.of(stored));

        authService.logout(new RefreshTokenRequest("old-token"));

        verify(refreshTokenRepository).delete(stored);
    }

    @Test
    void logoutDoesNotDeleteAnotherUsersToken() {
        User actor = user("ada@example.com", Role.CUSTOMER);
        User other = user("other@example.com", Role.CUSTOMER);
        RefreshToken stored = new RefreshToken();
        stored.setUser(other);
        when(currentUser.requireUser()).thenReturn(actor);
        when(jwtService.hashToken("old-token")).thenReturn("old-hash");
        when(refreshTokenRepository.findByTokenHashForUpdate("old-hash")).thenReturn(Optional.of(stored));

        assertThrows(ForbiddenException.class, () -> authService.logout(new RefreshTokenRequest("old-token")));
        verify(refreshTokenRepository, never()).delete(any());
    }

    @Test
    void ensureLocalAdminSkipsAnExistingAdmin() {
        when(userRepository.existsByEmailIgnoreCase("admin@cartgenie.local")).thenReturn(true);

        authService.ensureLocalAdmin();

        verify(userRepository, never()).save(any());
        verify(ledgerService, never()).transfer(any(), any(), any(Long.class), any(), any());
    }

    @Test
    void ensureLocalAdminFundsANewAdminFromTheOpeningFloat() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        UUID floatId = UUID.randomUUID();
        when(userRepository.existsByEmailIgnoreCase("admin@cartgenie.local")).thenReturn(false);
        when(passwordEncoder.encode("admin123")).thenReturn("hashed");
        stubNewUser(userId);
        stubNewAccount(accountId);
        stubOpeningFloat(floatId);

        authService.ensureLocalAdmin();

        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(userCaptor.capture());
        assertEquals(Role.ADMIN, userCaptor.getValue().getRole());
        assertEquals("admin@cartgenie.local", userCaptor.getValue().getEmail());
        verify(ledgerService).transfer(eq(floatId), eq(accountId), eq(50_000L), eq(LedgerReason.SEED), isNull());
        verify(refreshTokenRepository, never()).save(any());
    }

    @Test
    void customerWithTheExchangeKeyGetsAnAgentToken() {
        UUID userId = UUID.randomUUID();
        when(currentUser.requireDetails()).thenReturn(
                new CartGenieUserDetails(userId, "ada@example.com", "hash", "Ada", Role.CUSTOMER)
        );
        when(jwtService.generateAgentToken(userId, "ada@example.com")).thenReturn("agent-token");
        when(jwtService.agentTokenExpiresAt()).thenReturn(Instant.parse("2030-01-01T00:05:00Z"));

        AgentTokenResponse response = authService.issueAgentToken("exchange-secret");

        assertEquals("agent-token", response.token());
        verify(refundPolicyService).assertAgentRefundsEnabled();
    }

    @Test
    void missingOrWrongExchangeKeyIssuesNoToken() {
        UUID userId = UUID.randomUUID();
        when(currentUser.requireDetails()).thenReturn(
                new CartGenieUserDetails(userId, "ada@example.com", "hash", "Ada", Role.CUSTOMER)
        );

        assertThrows(ForbiddenException.class, () -> authService.issueAgentToken(null));
        assertThrows(ForbiddenException.class, () -> authService.issueAgentToken("wrong-key"));
        verify(jwtService, never()).generateAgentToken(any(), any());
    }

    @Test
    void adminManagerAndAgentTokensCannotAskForAnAgentToken() {
        UUID userId = UUID.randomUUID();
        for (Role role : new Role[] {Role.ADMIN, Role.STORE_MANAGER, Role.AGENT}) {
            when(currentUser.requireDetails()).thenReturn(
                    new CartGenieUserDetails(userId, "ada@example.com", "hash", "Ada", role)
            );
            assertThrows(ForbiddenException.class, () -> authService.issueAgentToken("exchange-secret"));
        }
        verify(jwtService, never()).generateAgentToken(any(), any());
    }

    @Test
    void killSwitchOffIssuesNoAgentToken() {
        UUID userId = UUID.randomUUID();
        when(currentUser.requireDetails()).thenReturn(
                new CartGenieUserDetails(userId, "ada@example.com", "hash", "Ada", Role.CUSTOMER)
        );
        doThrow(new AgentRefundsOffException()).when(refundPolicyService).assertAgentRefundsEnabled();

        assertThrows(AgentRefundsOffException.class, () -> authService.issueAgentToken("exchange-secret"));
        verify(jwtService, never()).generateAgentToken(any(), any());
    }

    private void stubIssuedTokens() {
        when(jwtService.generateAccessToken(any(), any(), any())).thenReturn("access-token");
        when(jwtService.generateRefreshToken()).thenReturn("refresh-token");
        when(jwtService.hashToken("refresh-token")).thenReturn("refresh-hash");
        when(jwtService.refreshTokenExpiresAt()).thenReturn(Instant.parse("2030-01-01T00:00:00Z"));
    }

    private void stubNewUser(UUID userId) {
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> {
            User user = invocation.getArgument(0);
            user.setId(userId);
            return user;
        });
    }

    private void stubNewAccount(UUID accountId) {
        when(accountRepository.save(any(Account.class))).thenAnswer(invocation -> {
            Account account = invocation.getArgument(0);
            account.setId(accountId);
            return account;
        });
    }

    private void stubOpeningFloat(UUID floatId) {
        Account openingFloat = new Account();
        openingFloat.setId(floatId);
        openingFloat.setCode(ShopDefaults.OPENING_FLOAT);
        when(accountRepository.findByCode(ShopDefaults.OPENING_FLOAT)).thenReturn(Optional.of(openingFloat));
    }

    private User user(String email, Role role) {
        User user = new User();
        user.setId(UUID.randomUUID());
        user.setEmail(email);
        user.setName("Ada");
        user.setRole(role);
        user.setPasswordHash("hashed");
        return user;
    }
}
