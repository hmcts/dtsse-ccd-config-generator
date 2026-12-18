-- When the SDK's background queues were last checked, and their summary last logged. Every instance of the service
-- tries to claim each check by moving checked_at on, and the one that succeeds checks every queue, so the queues are
-- checked once each interval however many instances there are.
create table ccd.queue_check (
    id             boolean primary key default true check (id),
    checked_at     timestamptz not null,
    summarised_at  timestamptz not null
);

insert into ccd.queue_check (checked_at, summarised_at) values ('-infinity', '-infinity');
