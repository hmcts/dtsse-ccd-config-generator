-- Wakes the Service Bus publisher when case events are queued, so they are sent without waiting for its schedule.
-- PostgreSQL delivers the notification when the inserting transaction commits.
create or replace function ccd.notify_message_queue_changed()
returns trigger as $$
begin
  perform pg_notify('ccd_message_queue_changed', '');
  return null;
end;
$$ language plpgsql;

create trigger trigger_notify_message_queue_changed
after insert on ccd.message_queue_candidates
for each statement
execute function ccd.notify_message_queue_changed();
