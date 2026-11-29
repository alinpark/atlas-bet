-- Shared transport only. Each consumer is restricted to one explicit project.
ALTER TABLE telegram_agent_inbox DROP CONSTRAINT telegram_agent_inbox_target_check;
ALTER TABLE telegram_agent_inbox ADD CONSTRAINT telegram_agent_inbox_target_check
    CHECK (target IN ('jackpot','trade','bet','studio','immobilier','land'));
CREATE INDEX telegram_agent_inbox_pending_target ON telegram_agent_inbox(target,chat_id,id)
    WHERE state <> 'DONE';

CREATE TABLE telegram_agent_delivery (
    target text NOT NULL CHECK (target IN ('trade','bet','studio','immobilier','land')),
    chat_id bigint NOT NULL,
    dedupe_key text NOT NULL,
    message_id bigint,
    sent_at timestamptz,
    PRIMARY KEY (target,chat_id,dedupe_key)
);
