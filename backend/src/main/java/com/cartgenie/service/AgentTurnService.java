package com.cartgenie.service;

import com.cartgenie.dto.AgentTurnResponse;
import com.cartgenie.dto.AgentTurnSummaryResponse;
import com.cartgenie.entity.AgentTurn;
import com.cartgenie.entity.Role;
import com.cartgenie.exception.BadRequestException;
import com.cartgenie.exception.DuplicateAgentTurnException;
import com.cartgenie.exception.ForbiddenException;
import com.cartgenie.exception.NotFoundException;
import com.cartgenie.repository.AgentTurnRepository;
import com.cartgenie.security.CurrentUser;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Saves the assistant's flight records and shows them to admins. */
@Service
public class AgentTurnService {

    /** Largest accepted record, in bytes (1 MiB). */
    public static final int MAX_RECORD_BYTES = 1024 * 1024;

    private final AgentTurnRepository agentTurnRepository;
    private final CurrentUser currentUser;
    private final ObjectMapper objectMapper;

    public AgentTurnService(
            AgentTurnRepository agentTurnRepository,
            CurrentUser currentUser,
            ObjectMapper objectMapper
    ) {
        this.agentTurnRepository = agentTurnRepository;
        this.currentUser = currentUser;
        this.objectMapper = objectMapper;
    }

    /**
     * Saves one record. Only the ids and the time are checked. The JSON is stored as it arrived.
     *
     * @param rawBody record as a JSON object
     * @return the saved turn
     * @throws BadRequestException if the body is empty, too large, not a JSON object, or a required
     *     field is missing or invalid
     * @throws DuplicateAgentTurnException if the turn is already saved
     */
    @Transactional
    public AgentTurnResponse save(String rawBody) {
        if (rawBody == null || rawBody.isBlank()) {
            throw new BadRequestException("Record body is required");
        }
        if (rawBody.getBytes(StandardCharsets.UTF_8).length > MAX_RECORD_BYTES) {
            throw new BadRequestException("Record is too large");
        }

        JsonNode node = readJson(rawBody);
        UUID turnId = requiredUuid(node, "turn_id");
        UUID customerId = requiredUuid(node, "customer_id");
        String sessionId = requiredText(node, "session_id");
        Instant turnTime = requiredTime(node, "time");

        // Gives a clear message. The unique constraint still catches two posts that arrive
        // together.
        if (agentTurnRepository.existsByTurnId(turnId)) {
            throw new DuplicateAgentTurnException();
        }

        AgentTurn turn = new AgentTurn();
        turn.setTurnId(turnId);
        turn.setCustomerId(customerId);
        turn.setSessionId(sessionId);
        turn.setTurnTime(turnTime);
        turn.setRecord(rawBody);
        return AgentTurnResponse.from(agentTurnRepository.save(turn));
    }

    /**
     * Returns every saved turn without its full record, newest first.
     *
     * @return the turn list
     * @throws ForbiddenException if the caller is not an admin
     */
    @Transactional(readOnly = true)
    public List<AgentTurnSummaryResponse> listForAdmin() {
        requireAdmin();
        return agentTurnRepository.findAllByOrderByCreatedAtDesc().stream()
                .map(turn -> AgentTurnSummaryResponse.from(turn, customerMessage(turn.getRecord())))
                .toList();
    }

    /**
     * Returns one turn with its full record.
     *
     * @param turnId id created by the agent
     * @return the turn
     * @throws ForbiddenException if the caller is not an admin
     * @throws NotFoundException if the turn does not exist
     */
    @Transactional(readOnly = true)
    public AgentTurnResponse getForAdmin(UUID turnId) {
        requireAdmin();
        AgentTurn turn = agentTurnRepository.findByTurnId(turnId)
                .orElseThrow(() -> new NotFoundException("Turn not found"));
        return AgentTurnResponse.from(turn);
    }

    private void requireAdmin() {
        if (currentUser.requireDetails().getRole() != Role.ADMIN) {
            throw new ForbiddenException("Admin role required");
        }
    }

    /**
     * Reads what the customer asked from a stored record. When {@code customer_message} is missing,
     * the last human line of the model context is used instead.
     *
     * @param record stored JSON
     * @return the message, or an empty string when it cannot be read
     */
    String customerMessage(String record) {
        if (record == null || record.isBlank()) {
            return "";
        }
        try {
            JsonNode node = objectMapper.readTree(record);
            if (node == null || !node.isObject()) {
                return "";
            }
            JsonNode direct = node.get("customer_message");
            if (direct != null && !direct.asText().isBlank()) {
                return direct.asText();
            }
            JsonNode context = node.get("context");
            if (context == null || context.isNull()) {
                return "";
            }
            return lastHumanLine(context.asText());
        // One unreadable record must not break the whole list.
        } catch (Exception ex) {
            return "";
        }
    }

    /**
     * Finds the last customer line in a stored model context, where the Python agent wrote customer
     * messages as {@code human: } followed by the text. Only older records need this, because newer
     * ones have {@code customer_message} and no context. Returns an empty string if no line matches.
     */
    private static String lastHumanLine(String context) {
        String last = "";
        for (String line : context.split("\n")) {
            if (line.startsWith("human: ")) {
                last = line.substring("human: ".length());
            }
        }
        return last;
    }

    private JsonNode readJson(String rawBody) {
        try {
            JsonNode node = objectMapper.readTree(rawBody);
            if (node == null || !node.isObject()) {
                throw new BadRequestException("Malformed JSON request");
            }
            return node;
        // Keep our own error from being caught by the general handler below.
        } catch (BadRequestException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BadRequestException("Malformed JSON request");
        }
    }

    private static UUID requiredUuid(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull() || value.asText().isBlank()) {
            throw new BadRequestException(field + " is required");
        }
        try {
            return UUID.fromString(value.asText().trim());
        } catch (IllegalArgumentException ex) {
            throw new BadRequestException(field + " is invalid");
        }
    }

    private static String requiredText(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull() || value.asText().isBlank()) {
            throw new BadRequestException(field + " is required");
        }
        return value.asText();
    }

    private static Instant requiredTime(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull() || value.asText().isBlank()) {
            throw new BadRequestException(field + " is required");
        }
        String text = value.asText().trim();
        try {
            return Instant.parse(text);
        } catch (DateTimeParseException ignored) {
            try {
                // Python writes offsets such as +00:00, which Instant.parse does not accept on
                // every Java version.
                return OffsetDateTime.parse(text).toInstant();
            } catch (DateTimeParseException ex) {
                throw new BadRequestException(field + " is invalid");
            }
        }
    }
}
