# Database auditing

The decentralised runtime can audit row-level changes made by a service during a CCD case event. Auditing is opt-in: a
service attaches the runtime trigger to each service-owned table it wants to audit.

Audit entries are written to `ccd.audit_log` in the same transaction as the service data and the corresponding
`ccd.case_event`.

## Data model

Each audit entry contains:

| Column | Meaning |
| --- | --- |
| `id` | Monotonically increasing audit entry identifier and ordering within an event |
| `case_event_id` | Deferred, cascading foreign key to `ccd.case_event.id` |
| `table_schema` / `table_name` | Origin of the changed row |
| `operation` | `INSERT`, `UPDATE` or `DELETE` from the `ccd.audit_operation` enum |
| `old_values` | Complete row before an update or delete, represented as JSONB |
| `new_values` | Complete row after an insert or update, represented as JSONB |

Every inserted, updated or deleted row produces one audit entry, including an update that leaves the stored values
unchanged. A statement affecting several rows produces one audit entry per row.

## Enabling a table

Enable auditing for a table by calling the runtime helper in an application Flyway migration:

```sql
call ccd.attach_case_event_auditing_v1('public.case_notes'::regclass);
```

Calling the helper more than once for the same table fails because the audit trigger already exists.

Audited `INSERT`, `UPDATE` and `DELETE` operations must use the same database transaction as the decentralised event;
attempted operations outside an event context are rejected.

`TRUNCATE` is an exception. PostgreSQL does not run row-level triggers for `TRUNCATE`, so it is neither audited nor
rejected when there is no event context. Services must not use `TRUNCATE` on audited tables outside deliberate database
maintenance.

## Trust boundary

This feature provides a transactionally consistent, event-linked history of application data changes. It is not a
tamper-resistant database security audit log. Code running with the service database credentials is inside the trust
boundary: it can set `ccd.audit_disabled`, and a table owner or database administrator can disable the triggers or alter
the audit data.

## Zero downtime rollout

The SDK upgrade and trigger migration must be deployed in separate releases.

1. Deploy the latest decentralised runtime, without any audit triggers, to every application instance.
2. In a later release deploy the Flyway migration that adds the audit triggers.

## Querying changes

Join to `ccd.case_event` for event time and actor information:

```sql
select
    event.created_date,
    event.event_id,
    event.user_id,
    audit.table_schema,
    audit.table_name,
    audit.operation,
    audit.old_values,
    audit.new_values
from ccd.audit_log audit
join ccd.case_event event on event.id = audit.case_event_id
where audit.case_event_id = :case_event_id
order by audit.id;
```

For an update, changed columns can be derived:

```sql
select old_value.key,
       old_value.value as old_value,
       new_value.value as new_value
from ccd.audit_log audit
cross join lateral jsonb_each(audit.old_values) old_value
join lateral jsonb_each(audit.new_values) new_value using (key)
where audit.id = :audit_id
  and audit.operation = 'UPDATE'
  and old_value.value is distinct from new_value.value;
```

## Retention and maintenance

Audit entries are deleted with their `ccd.case_event` during case disposal. The disposal transaction sets
`ccd.audit_disabled` while invoking the service disposal policy and deleting `ccd.case_data`. This lets foreign-key
cascades remove audited service rows without creating audit entries that would immediately be deleted.

## Case event data history

Separately from `ccd.audit_log`, the runtime always keeps a history of event data, without any opt-in. The
`audit_case_event_changes` trigger on `ccd.case_event` copies the full event data JSON, with the IDAM id of the
user making the change, into `ccd.case_event_audit` whenever an event's `data` is updated. That table therefore holds
copies of personal data. Its rows are deleted with their `ccd.case_event` during case disposal, through the same
cascade as `ccd.audit_log`.
