package com.cartgenie.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cartgenie.dto.RefundPolicyResponse;
import com.cartgenie.dto.UpdateRefundPolicyRequest;
import com.cartgenie.entity.ProductReview;
import com.cartgenie.entity.RefundPolicy;
import com.cartgenie.entity.Role;
import com.cartgenie.entity.User;
import com.cartgenie.exception.AgentRefundsOffException;
import com.cartgenie.exception.BadRequestException;
import com.cartgenie.exception.ForbiddenException;
import com.cartgenie.repository.ProductReviewRepository;
import com.cartgenie.repository.RefundPolicyRepository;
import com.cartgenie.security.CartGenieUserDetails;
import com.cartgenie.security.CurrentUser;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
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
    private ProductReviewRepository productReviewRepository;

    @Mock
    private CurrentUser currentUser;

    @Mock
    private AuditService auditService;

    private RefundPolicyService refundPolicyService;
    private User actor;
    private RefundPolicy policy;

    @BeforeEach
    void setUp() {
        refundPolicyService = new RefundPolicyService(refundPolicyRepository, productReviewRepository, currentUser, auditService);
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
        policy.setUnresolvedHandoffTurns(3);
        policy.setCleanRecordMinReviews(3);
        policy.setCleanRecordMinRating(4);
        policy.setAgentRefundsEnabled(false);
        policy.setVersion(0);
        lenient().when(currentUser.requireUser()).thenReturn(actor);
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
        assertEquals(3, adminView.unresolvedHandoffTurns());
        assertEquals(3, adminView.cleanRecordMinReviews());
        assertEquals(4, adminView.cleanRecordMinRating());
        assertEquals(false, adminView.agentRefundsEnabled());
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
        assertEquals(3, publicView.unresolvedHandoffTurns());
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
                new UpdateRefundPolicyRequest(25, 14, false, 25, "Returns are accepted within fourteen days of payment.", 4, 6, 5, 6, 3)
        );
        RefundPolicyResponse limitOnly = refundPolicyService.update(
                new UpdateRefundPolicyRequest(0, null, null, null, null, null, null, null, null, null)
        );

        assertEquals(25, updated.autoRefundLimitPercent());
        assertEquals(14, updated.refundWindowDays());
        assertEquals(false, updated.allowPartialRefund());
        assertEquals(25, updated.maxPartialPercent());
        assertEquals("Returns are accepted within fourteen days of payment.", updated.customerTerms());
        assertEquals(4, updated.refundFollowUpLimit());
        assertEquals(6, updated.orderFollowUpLimit());
        assertEquals(5, updated.unresolvedHandoffTurns());
        assertEquals(6, updated.cleanRecordMinReviews());
        assertEquals(3, updated.cleanRecordMinRating());
        verify(auditService).record(
                eq(actor),
                eq(Role.ADMIN),
                eq(AuditService.REFUND_POLICY_CHANGED),
                eq("REFUND_POLICY"),
                isNull(),
                contains("autoRefundLimitPercent 0 -> 25")
        );
        assertEquals(0, limitOnly.autoRefundLimitPercent());
        assertEquals(14, limitOnly.refundWindowDays());
        assertEquals(false, limitOnly.allowPartialRefund());
        assertEquals(25, limitOnly.maxPartialPercent());
        assertEquals("Returns are accepted within fourteen days of payment.", limitOnly.customerTerms());
        assertEquals(4, limitOnly.refundFollowUpLimit());
        assertEquals(6, limitOnly.orderFollowUpLimit());
        assertEquals(5, limitOnly.unresolvedHandoffTurns());
        assertEquals(6, limitOnly.cleanRecordMinReviews());
        assertEquals(3, limitOnly.cleanRecordMinRating());
    }

    @Test
    void managerCannotChangeTheRules() {
        actor.setRole(Role.STORE_MANAGER);

        assertThrows(
                ForbiddenException.class,
                () -> refundPolicyService.update(new UpdateRefundPolicyRequest(25, null, null, null, null, null, null, null, null, null))
        );
        assertEquals(0, policy.getAutoRefundLimitPercent());
        verify(refundPolicyRepository, never()).save(any());
    }

    @Test
    void limitPercentOutsideZeroToOneHundredIsRejected() {
        assertThrows(
                BadRequestException.class,
                () -> refundPolicyService.update(new UpdateRefundPolicyRequest(-1, null, null, null, null, null, null, null, null, null))
        );
        assertThrows(
                BadRequestException.class,
                () -> refundPolicyService.update(new UpdateRefundPolicyRequest(101, null, null, null, null, null, null, null, null, null))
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
                () -> refundPolicyService.update(new UpdateRefundPolicyRequest(null, null, null, null, null, 0, null, null, null, null))
        );
        assertThrows(
                BadRequestException.class,
                () -> refundPolicyService.update(new UpdateRefundPolicyRequest(null, null, null, null, null, null, 21, null, null, null))
        );
        assertEquals(5, policy.getRefundFollowUpLimit());
        assertEquals(5, policy.getOrderFollowUpLimit());
        verify(refundPolicyRepository, never()).save(any());
    }

    @Test
    void unresolvedHandoffTurnsOutsideTwoToFiveIsRejected() {
        assertThrows(
                BadRequestException.class,
                () -> refundPolicyService.update(new UpdateRefundPolicyRequest(null, null, null, null, null, null, null, 1, null, null))
        );
        assertThrows(
                BadRequestException.class,
                () -> refundPolicyService.update(new UpdateRefundPolicyRequest(null, null, null, null, null, null, null, 6, null, null))
        );
        assertEquals(3, policy.getUnresolvedHandoffTurns());
        verify(refundPolicyRepository, never()).save(any());
    }

    @Test
    void cleanRecordValuesOutOfRangeAreRejected() {
        assertThrows(
                BadRequestException.class,
                () -> refundPolicyService.update(new UpdateRefundPolicyRequest(null, null, null, null, null, null, null, null, 101, null))
        );
        assertThrows(
                BadRequestException.class,
                () -> refundPolicyService.update(new UpdateRefundPolicyRequest(null, null, null, null, null, null, null, null, null, 6))
        );
        assertEquals(3, policy.getCleanRecordMinReviews());
        assertEquals(4, policy.getCleanRecordMinRating());
        verify(refundPolicyRepository, never()).save(any());
    }

    @Test
    void cleanRecordNeedsEnoughReviewsAndNoLowRating() {
        assertEquals(false, cleanRecordWith(5, 5));
        assertTrue(cleanRecordWith(5, 4, 5));
        assertEquals(false, cleanRecordWith(5, 5, 5, 5, 3));

        policy.setCleanRecordMinRating(3);
        assertTrue(cleanRecordWith(5, 5, 5, 5, 3));

        policy.setCleanRecordMinReviews(0);
        assertEquals(false, cleanRecordWith(5, 5, 5));
    }

    @Test
    void cleanRecordIgnoresTheCustomersOwnReview() {
        UUID inventoryId = UUID.randomUUID();
        ProductReview own = review(1);
        when(productReviewRepository.findByInventoryItemId(inventoryId))
                .thenReturn(List.of(review(5), review(4), review(5), own));

        assertTrue(refundPolicyService.hasCleanRecord(inventoryId, own.getUser().getId()));
        assertEquals(false, refundPolicyService.hasCleanRecord(inventoryId, UUID.randomUUID()));
    }

    private boolean cleanRecordWith(int... ratings) {
        UUID inventoryId = UUID.randomUUID();
        List<ProductReview> reviews = java.util.Arrays.stream(ratings).mapToObj(this::review).toList();
        lenient().when(productReviewRepository.findByInventoryItemId(inventoryId)).thenReturn(reviews);
        return refundPolicyService.hasCleanRecord(inventoryId, UUID.randomUUID());
    }

    private ProductReview review(int rating) {
        User reviewer = new User();
        reviewer.setId(UUID.randomUUID());
        ProductReview review = new ProductReview();
        review.setUser(reviewer);
        review.setRating(rating);
        return review;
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
    void adminCanFlipTheKillSwitchAndAReasonIsRequired() {
        RefundPolicyResponse on = refundPolicyService.setAgentRefundsEnabled(true, "Turn assistant refunds on for a demo");

        assertTrue(on.agentRefundsEnabled());
        verify(auditService).record(
                eq(actor),
                eq(Role.ADMIN),
                eq(AuditService.AGENT_REFUNDS_SWITCHED),
                eq("REFUND_POLICY"),
                isNull(),
                contains("Turn assistant refunds on for a demo")
        );

        assertThrows(
                BadRequestException.class,
                () -> refundPolicyService.setAgentRefundsEnabled(false, "  ")
        );
    }

    @Test
    void managerCustomerAndAgentCannotFlipTheKillSwitch() {
        actor.setRole(Role.STORE_MANAGER);
        assertThrows(
                ForbiddenException.class,
                () -> refundPolicyService.setAgentRefundsEnabled(true, "Manager should not flip this")
        );
        actor.setRole(Role.CUSTOMER);
        assertThrows(
                ForbiddenException.class,
                () -> refundPolicyService.setAgentRefundsEnabled(true, "Customer should not flip this")
        );
        actor.setRole(Role.AGENT);
        assertThrows(
                ForbiddenException.class,
                () -> refundPolicyService.setAgentRefundsEnabled(true, "Agent should not flip this")
        );
        verify(refundPolicyRepository, never()).save(any());
    }

    @Test
    void killSwitchOffRefusesAgentRefundsAndAMissingRowDoesToo() {
        assertThrows(AgentRefundsOffException.class, () -> refundPolicyService.assertAgentRefundsEnabled());

        policy.setAgentRefundsEnabled(true);
        refundPolicyService.assertAgentRefundsEnabled();

        when(refundPolicyRepository.findById(RefundPolicy.SINGLETON_ID)).thenReturn(Optional.empty());
        assertThrows(IllegalStateException.class, () -> refundPolicyService.assertAgentRefundsEnabled());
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
