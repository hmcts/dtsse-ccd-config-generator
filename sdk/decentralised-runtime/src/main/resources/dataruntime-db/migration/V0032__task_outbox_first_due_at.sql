-- When a task first became due. Claiming a task moves next_attempt_at and updated on, so neither says how long the task
-- has been outstanding; this is set on the first claim and kept on later ones.
alter table ccd.task_outbox add column first_due_at timestamp;
