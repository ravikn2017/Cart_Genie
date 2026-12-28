package com.cartgenie.controller;

import com.cartgenie.dto.AgentTurnResponse;
import com.cartgenie.dto.AgentTurnSummaryResponse;
import com.cartgenie.exception.BadRequestException;
import com.cartgenie.service.AgentTurnService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Endpoints that save the assistant's flight records and show them to admins. */
@RestController
@RequestMapping("/api/v1/agent-turns")
@Tag(name = "Agent turns")
public class AgentTurnController {

    private final AgentTurnService agentTurnService;

    public AgentTurnController(AgentTurnService agentTurnService) {
        this.agentTurnService = agentTurnService;
    }

    /**
     * Saves one flight record. The raw body is read by hand, so its size is limited and it is
     * stored exactly as sent.
     *
     * @param request request with the record as a JSON body
     * @return the saved turn, with status 201
     * @throws IOException if the body cannot be read
     * @throws BadRequestException if the record is too large or invalid
     * @throws com.cartgenie.exception.DuplicateAgentTurnException if the turn is already saved
     */
    @PostMapping
    @PreAuthorize("hasAuthority('AGENT_RECORDER')")
    @Operation(summary = "Save one flight record. Recorder key only")
    public ResponseEntity<AgentTurnResponse> save(HttpServletRequest request) throws IOException {
        if (request.getContentLengthLong() > AgentTurnService.MAX_RECORD_BYTES) {
            throw new BadRequestException("Record is too large");
        }
        // Content-Length can be missing or wrong. Reading one byte past the limit shows whether the
        // body is too large without loading all of it.
        byte[] body = request.getInputStream().readNBytes(AgentTurnService.MAX_RECORD_BYTES + 1);
        if (body.length > AgentTurnService.MAX_RECORD_BYTES) {
            throw new BadRequestException("Record is too large");
        }
        String rawBody = new String(body, StandardCharsets.UTF_8);
        return ResponseEntity.status(HttpStatus.CREATED).body(agentTurnService.save(rawBody));
    }

    /**
     * Returns every saved turn without its full record. Admin only.
     *
     * @return the turns, newest first
     */
    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "List saved turns. Admin only. The full record is omitted")
    public List<AgentTurnSummaryResponse> list() {
        return agentTurnService.listForAdmin();
    }

    /**
     * Returns one turn with its full record. Admin only.
     *
     * @param turnId id created by the agent
     * @return the turn
     * @throws com.cartgenie.exception.NotFoundException if the turn does not exist
     */
    @GetMapping("/{turnId}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Open one saved turn, including the stored record. Admin only")
    public AgentTurnResponse get(@PathVariable UUID turnId) {
        return agentTurnService.getForAdmin(turnId);
    }
}
