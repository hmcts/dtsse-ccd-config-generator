-- Background work, such as rebuilding every case's document, waits behind work from case events:
-- jobs are claimed lowest priority first, then oldest first. 0 is a case event's; 1 is background.
alter table bundling.doc_job add column priority smallint not null default 0;

drop index bundling.idx_doc_job_due;
create index idx_doc_job_due on bundling.doc_job (priority, coalesce(next_attempt_at, submitted_at));
