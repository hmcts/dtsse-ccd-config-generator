-- When each background queue was last checked, and when its state was last logged, so that one instance of the
-- service checks a queue each interval rather than every instance. Rows are added on first check.
create table ccd.queue_check (
    queue       text primary key,
    checked_at  timestamptz not null,
    logged_at   timestamptz not null
);
