-- Transport queue only: scientific data stays in Atlas Jackpot's own database.
CREATE TABLE telegram_agent_inbox (
    id bigserial PRIMARY KEY,
    target text NOT NULL CHECK (target = 'jackpot'),
    chat_id bigint NOT NULL,
    message_id bigint NOT NULL,
    text text NOT NULL CHECK (length(text) BETWEEN 1 AND 4000),
    state text NOT NULL DEFAULT 'PENDING' CHECK (state IN ('PENDING','RUNNING','READY_REPLY','DONE')),
    created_at timestamptz NOT NULL DEFAULT now(),
    claimed_at timestamptz,
    response text,
    finished_at timestamptz,
    UNIQUE (chat_id, message_id)
);
