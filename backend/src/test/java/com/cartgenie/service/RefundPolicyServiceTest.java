package com.cartgenie.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.cartgenie.dto.RefundPolicyResponse;
import com.cartgenie.dto.UpdateRefundPolicyRequest;
import com.cartgenie.entity.RefundPolicy;
import com.cartgenie.entity.Role;
import com.cartgenie.entity.User;
import com.cartgenie.exception.BadRequestException;
import com.cartgenie.exception.ForbiddenException;
import com.cartgenie.repository.RefundPolicyRepository;
import com.cartgenie.security.CartGenieUserDetails;
import com.cartgenie.security.CurrentUser;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class RefundPolicyServiceTest {

    @Mock
    private RefundPolicyRepository refundPolicyRepository;

    @Mock
    private CurrentUser currentUser;

    private RefundPolicyService refundPolicyService;
    private User actor;
    private RefundPolicy policy;

    @BeforeEach
    void setUp() {
        refundPolicyService = new RefundPolicyService(refundPolicyRepository, currentUser);
        actor = new User();
        actor.setId(UUID.randomUUID());
        actor.setEmail("admin@example.com");
        actor.setName("Ada");
        actor.setRole(Role.ADMIN);
        policy = new RefundPolicy();
        policy.setId(RefundPolicy.SINGLETON_ID);
        policy.setAutoRefundLimitPercent(0);
        policy.setRefundWindowDays(30);
        policy.setAllowPartialRefund(true);
        policy.setMaxPartialPercent(50);
        policy.setCustomerTerms("Paid orders may be refunded within the shop refund window.");
        policy.setRefundFollowUpLimit(5);
        policy.setOrderFollowUpLimit(5);
        policy.setVersion(0);
        lenient().when(currentUser.requireDetails()).thenAnswer(invocation -> new CartGenieUserDetails(
                actor.getId(),
                actor.getEmail(),
                "hash",
                actor.getName(),
                actor.getRole()
        ));
        lenient().when(refundPolicyRepository.findById(RefundPolicy.SINGLETON_ID)).thenReturn(Optional.of(policy));
        lenient().when(refundPolicyRepository.save(any(RefundPolicy.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void defaultsAreReadableByAdminAndManager() {
        RefundPolicyResponse adminView = refundPolicyService.getForStaff();
        actor.setRole(Role.STORE_MANAGER);
        RefundPolicyResponse managerView = refundPolicyService.getForStaff();

        assertEquals(0, adminView.autoRefundLimitPercent());
        assertEquals(30, adminView.refundWindowDays());
        assertTrue(adminView.allowPartialRefund());
        assertEquals(50, adminView.maxPartialPercent());
        assertEquals("Paid orders may be refunded within the shop refund window.", adminView.customerTerms());
        assertEquals(5, adminView.refundFollowUpLimit());
        assertEquals(5, adminView.orderFollowUpLimit());
        assertEquals(adminView, managerView);
    }

    @Test
    void publicTermsHideTheAutoRefundLimit() {
        var publicView = refundPolicyService.getPublicTerms();

        assertEquals(30, publicView.refundWindowDays());
        assertTrue(publicView.allowPartialRefund());
        assertEquals(50, publicView.maxPartialPercent());
        assertEquals("Paid orders may be refunded within the shop refund window.", publicView.customerTerms());
        assertEquals(5, publicView.refundFollowUpLimit());
        assertEquals(5, publicView.orderFollowUpLimit());
    }

    @Test
    void customerCannotReadThePolicy() {
        actor.setRole(Role.CUSTOMER);

        assertThrows(ForbiddenException.class, () -> refundPolicyService.getForStaff());
    }

    @Test
    void agentReadsTheSamePolicyAndStaffCannotUseTheAgentRead() {
        actor.setRole(Role.AGENT);
        RefundPolicyResponse agentView = refundPolicyService.getForAgent();
        actor.setRole(Role.ADMIN);

        assertEquals(30, agentView.refundWindowDays());
        assertThrows(ForbiddenException.class, () -> refundPolicyService.getForAgent());
    }

    @Test
    void adminCanChangeTheRulesAndOmittedFieldsStay() {
        RefundPolicyResponse updated = refundPolicyService.update(
                new UpdateRefundPolicyRequest(25, 14, false, 25, "Returns are accepted within fourteen days of payment.", 4, 6)
        );
        RefundPolicyResponse limitOnly = refundPolicyService.update(
                new UpdateRefundPolicyRequest(0, null, null, null, null, null, null)
        );

        assertEquals(25, updated.autoRefundLimitPercent());
        assertEquals(14, updated.refundWindowDays());
        assertEquals(false, updated.allowPartialRefund());
        assertEquals(25, updated.maxPartialPercent());
        assertEquals("Returns are accepted within fourteen days of payment.", updated.customerTerms());
        assertEquals(4, updated.refundFollowUpLimit());
        assertEquals(6, updated.orderFollowUpLimit());
        assertEquals(0, limitOnly.autoRefundLimitPercent());
        assertEquals(14, limitOnly.refundWindowDays());
        assertEquals(false, limitOnly.allowPartialRefund());
        assertEquals(25, limitOnly.maxPartialPercent());
        assertEquals("Returns are accepted within fourteen days of payment.", limitOnly.customerTerms());
        assertEquals(4, limitOnly.refundFollowUpLimit());
        assertEquals(6, limitOnly.orderFollowUpLimit());
    }

    @Test
    void managerCannotChangeTheRules() {
        actor.setRole(Role.STORE_MANAGER);

        assertThrows(
                ForbiddenException.class,
                () -> refundPolicyService.update(new UpdateRefundPolicyRequest(25, null, null, null, null, null, null))
        );
        assertEquals(0, policy.getAutoRefundLimitPercent());
        verify(refundPolicyRepository, never()).save(any());
    }

    @Test
    void limitPercentOutsideZeroToOneHundredIsRejected() {
        assertThrows(
                BadRequestException.class,
                () -> refundPolicyService.update(new UpdateRefundPolicyRequest(-1, null, null, null, null, null, null))
        );
        assertThrows(
                BadRequestException.class,
                () -> refundPolicyService.update(new UpdateRefundPolicyRequest(101, null, null, null, null, null, null))
        );
        assertEquals(0, policy.getAutoRefundLimitPercent());
        verify(refundPolicyRepository, never()).save(any());
    }

    @Test
    void autoRefundUsesThePercentOfTheItemValue() {
        policy.setAutoRefundLimitPercent(20);

        assertTrue(refundPolicyService.withinAutoRefundLimit(5_000, 1_000));
        assertEquals(false, refundPolicyService.withinAutoRefundLimit(5_000, 1_001));
        assertEquals(false, refundPolicyService.withinAutoRefundLimit(5_000, 5_000));

        policy.setAutoRefundLimitPercent(0);
        assertEquals(false, refundPolicyService.withinAutoRefundLimit(5_000, 1));

        policy.setAutoRefundLimitPercent(100);
        assertTrue(refundPolicyService.withinAutoRefundLimit(5_000, 5_000));
    }

    @Test
    void followUpLimitOutsideOneToTwentyIsRejected() {
        assertThrows(
                BadRequestException.class,
                () -> refundPolicyService.update(new UpdateRefundPolicyRequest(null, null, null, null, null, 0, null))
        );
        assertThrows(
                BadRequestException.class,
                () -> refundPolicyService.update(new UpdateRefundPolicyRequest(null, null, null, null, null, null, 21))
        );
        assertEquals(5, policy.getRefundFollowUpLimit());
        assertEquals(5, policy.getOrderFollowUpLimit());
        verify(refundPolicyRepository, never()).save(any());
    }

    @Test
    void agentRulesAllowARecentPartialWithinThePercent() {
        refundPolicyService.assertAgentRefundAllowed(Instant.now().minus(2, ChronoUnit.DAYS), true, 5_000, 2_500);
    }

    @Test
    void agentRulesRejectAnOrderOutsideTheWindow() {
        Instant oldOrder = Instant.now().minus(31, ChronoUnit.DAYS);

        assertThrows(
                BadRequestException.class,
                () -> refundPolicyService.assertAgentRefundAllowed(oldOrder, false, 0, 2_500)
        );
    }

    @Test
    void agentRulesRejectAPartialWhenPartialsAreOffOrOverThePercent() {
        policy.setAllowPartialRefund(false);
        assertThrows(
                BadRequestException.class,
                () -> refundPolicyService.assertAgentRefundAllowed(Instant.now(), true, 5_000, 1_000)
        );

        policy.setAllowPartialRefund(true);
        assertThrows(
                BadRequestException.class,
                () -> refundPolicyService.assertAgentRefundAllowed(Instant.now(), true, 5_000, 2_501)
        );
    }
}
