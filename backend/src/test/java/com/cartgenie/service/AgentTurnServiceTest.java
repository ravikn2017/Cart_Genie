package com.cartgenie.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cartgenie.dto.AgentTurnResponse;
import com.cartgenie.dto.AgentTurnSummaryResponse;
import com.cartgenie.entity.AgentTurn;
import com.cartgenie.entity.Role;
import com.cartgenie.exception.BadRequestException;
import com.cartgenie.exception.DuplicateAgentTurnException;
import com.cartgenie.exception.ForbiddenException;
import com.cartgenie.repository.AgentTurnRepository;
import com.cartgenie.security.CartGenieUserDetails;
import com.cartgenie.security.CurrentUser;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class AgentTurnServiceTest {

    private static final UUID TURN_ID = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");
    private static final UUID CUSTOMER_ID = UUID.fromString("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb");

    @Mock
    private AgentTurnRepository agentTurnRepository;

    @Mock
    private CurrentUser currentUser;

    private AgentTurnService service;

    @BeforeEach
    void setUp() {
        service = new AgentTurnService(agentTurnRepository, currentUser, new ObjectMapper());
    }

    @Test
    void saveStoresTheExactPostedBody() {
        String body = recordJson("first");
        when(agentTurnRepository.existsByTurnId(TURN_ID)).thenReturn(false);
        when(agentTurnRepository.save(any(AgentTurn.class))).thenAnswer(invocation -> invocation.getArgument(0));

        AgentTurnResponse saved = service.save(body);

        ArgumentCaptor<AgentTurn> captor = ArgumentCaptor.forClass(AgentTurn.class);
        verify(agentTurnRepository).save(captor.capture());
        assertEquals(body, captor.getValue().getRecord());
        assertEquals(TURN_ID, saved.turnId());
        assertEquals(CUSTOMER_ID, saved.customerId());
        assertEquals(body, saved.record());
    }

    @Test
    void duplicateTurnIdLeavesTheFirstRowUnchanged() {
        when(agentTurnRepository.existsByTurnId(TURN_ID)).thenReturn(true);

        assertThrows(DuplicateAgentTurnException.class, () -> service.save(recordJson("second")));
        verify(agentTurnRepository, never()).save(any());
    }

    @Test
    void missingCustomerIdIsRejected() {
        String body = "{\"turn_id\":\"" + TURN_ID + "\",\"session_id\":\"s1\",\"time\":\"2026-12-27T07:00:00+00:00\"}";
        assertThrows(BadRequestException.class, () -> service.save(body));
    }

    @Test
    void oversizedBodyIsRejected() {
        String body = "x".repeat(AgentTurnService.MAX_RECORD_BYTES + 1);
        assertThrows(BadRequestException.class, () -> service.save(body));
    }

    @Test
    void listOmitsTheRecordAndRequiresAdmin() {
        when(currentUser.requireDetails()).thenReturn(admin());
        AgentTurn turn = stored("{\"reply\":\"ok\",\"customer_message\":\"Where is my mug?\"}");
        when(agentTurnRepository.findAllByOrderByCreatedAtDesc()).thenReturn(List.of(turn));

        List<AgentTurnSummaryResponse> listed = service.listForAdmin();

        assertEquals(1, listed.size());
        assertEquals(TURN_ID, listed.get(0).turnId());
        assertEquals("Where is my mug?", listed.get(0).customerMessage());
    }

    @Test
    void listReadsTheLastCustomerLineFromAnOlderFatRecord() {
        when(currentUser.requireDetails()).thenReturn(admin());
        AgentTurn turn = stored("{\"context\":\"rules\\n\\nhuman: first\\n\\nai: hi\\n\\nhuman: second\"}");
        when(agentTurnRepository.findAllByOrderByCreatedAtDesc()).thenReturn(List.of(turn));

        List<AgentTurnSummaryResponse> listed = service.listForAdmin();

        assertEquals("second", listed.get(0).customerMessage());
    }

    @Test
    void storeManagerCannotListTurns() {
        when(currentUser.requireDetails()).thenReturn(manager());
        assertThrows(ForbiddenException.class, () -> service.listForAdmin());
    }

    @Test
    void getReturnsTheStoredRecord() {
        when(currentUser.requireDetails()).thenReturn(admin());
        when(agentTurnRepository.findByTurnId(TURN_ID)).thenReturn(Optional.of(stored("{\"reply\":\"ok\"}")));

        AgentTurnResponse opened = service.getForAdmin(TURN_ID);

        assertEquals("{\"reply\":\"ok\"}", opened.record());
    }

    private static String recordJson(String reply) {
        return "{\"turn_id\":\"" + TURN_ID + "\",\"customer_id\":\"" + CUSTOMER_ID
                + "\",\"session_id\":\"session-1\",\"time\":\"2026-12-27T07:00:00+00:00\",\"reply\":\""
                + reply + "\"}";
    }

    private static AgentTurn stored(String record) {
        AgentTurn turn = new AgentTurn();
        turn.setTurnId(TURN_ID);
        turn.setCustomerId(CUSTOMER_ID);
        turn.setSessionId("session-1");
        turn.setTurnTime(Instant.parse("2026-12-27T07:00:00Z"));
        turn.setRecord(record);
        turn.setCreatedAt(Instant.parse("2026-12-27T07:00:01Z"));
        return turn;
    }

    private static CartGenieUserDetails admin() {
        return new CartGenieUserDetails(UUID.randomUUID(), "admin@cartgenie.local", "hash", "Admin", Role.ADMIN);
    }

    private static CartGenieUserDetails manager() {
        return new CartGenieUserDetails(UUID.randomUUID(), "manager@cartgenie.local", "hash", "Manager", Role.STORE_MANAGER);
    }
}
