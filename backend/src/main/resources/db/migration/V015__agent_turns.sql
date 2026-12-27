CREATE TABLE agent_turns (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    turn_id UUID NOT NULL,
    customer_id UUID NOT NULL,
    session_id TEXT NOT NULL,
    turn_time TIMESTAMP WITH TIME ZONE NOT NULL,
    record TEXT NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    CONSTRAINT agent_turns_turn_id_unique UNIQUE (turn_id)
);

CREATE INDEX idx_agent_turns_created_at ON agent_turns (created_at DESC);
CREATE INDEX idx_agent_turns_customer_id ON agent_turns (customer_id);
