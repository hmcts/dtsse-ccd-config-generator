-- task_outbox.case_id references case_data(reference) with on delete cascade.
-- Without an index on it, every delete from case_data (retention disposal, the
-- data migration's clean-up) scans the whole outbox to find rows to cascade,
-- and processed outbox rows are never deleted, so each scan grows over time.
-- Every other foreign key onto case_data already has a supporting index.
create index concurrently idx_task_outbox_case_id
    on ccd.task_outbox (case_id);
