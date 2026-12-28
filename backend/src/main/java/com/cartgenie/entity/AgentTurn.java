package com.cartgenie.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** Flight record of one shopping assistant turn. Rows are written once and never updated. */
@Entity
@Table(name = "agent_turns")
public class AgentTurn {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    /** Id created by the agent. It is unique, so a repeated post cannot save the turn twice. */
    @Column(name = "turn_id", nullable = false, unique = true, updatable = false)
    private UUID turnId;

    /** Customer id as sent by the agent. It is a plain value with no foreign key to users. */
    @Column(name = "customer_id", nullable = false, updatable = false)
    private UUID customerId;

    @Column(name = "session_id", nullable = false, updatable = false)
    private String sessionId;

    /**
     * When the turn happened, according to the agent. {@code createdAt} is when it was saved here.
     */
    @Column(name = "turn_time", nullable = false, updatable = false)
    private Instant turnTime;

    /** The full JSON exactly as it was received. */
    @Column(nullable = false, updatable = false, columnDefinition = "TEXT")
    private String record;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public UUID getTurnId() {
        return turnId;
    }

    public void setTurnId(UUID turnId) {
        this.turnId = turnId;
    }

    public UUID getCustomerId() {
        return customerId;
    }

    public void setCustomerId(UUID customerId) {
        this.customerId = customerId;
    }

    public String getSessionId() {
        return sessionId;
    }

    public void setSessionId(String sessionId) {
        this.sessionId = sessionId;
    }

    public Instant getTurnTime() {
        return turnTime;
    }

    public void setTurnTime(Instant turnTime) {
        this.turnTime = turnTime;
    }

    public String getRecord() {
        return record;
    }

    public void setRecord(String record) {
        this.record = record;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
