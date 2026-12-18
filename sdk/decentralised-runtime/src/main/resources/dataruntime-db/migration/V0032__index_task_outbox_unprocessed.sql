-- The task outbox poller reads unprocessed rows in id order every second on
-- every replica. Processed rows are never deleted, so without this index the
-- poll walks the table's whole history to find the few live rows.
-- The predicate matches the poller's filter in TaskOutboxRepository exactly,
-- so the planner can prove the index applies.
create index concurrently idx_task_outbox_unprocessed_id
    on ccd.task_outbox (id)
    where status in ('NEW', 'FAILED', 'PROCESSING');
