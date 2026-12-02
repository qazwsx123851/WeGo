-- WeGo: payment records (openspec/changes/payment-records)
--
-- Run this in Supabase (SQL editor) BEFORE deploying the release that contains the Payment
-- entity. Production runs with ddl-auto: validate — without this table the application does
-- not start. It only adds; the release before does not notice it. Safe to run twice.
--
-- The table and the index are what Hibernate generates from com.wego.entity.Payment for
-- PostgreSQL. The last statement is for Supabase, not for Hibernate.
--
-- Done on the production database on 2026-12-02 (migration create_payments_table).

create table if not exists payments (
    id uuid not null,
    amount numeric(12,2) not null,
    created_at timestamp(6) with time zone not null,
    currency varchar(3) not null,
    payee_id uuid not null,
    payer_id uuid not null,
    recorded_by uuid,
    trip_id uuid not null,
    primary key (id)
);

create index if not exists idx_payment_trip_id
    on payments (trip_id);

-- Supabase gives its Data API roles (anon, authenticated) every right on a new table in
-- public. With row level security on and no policies, they reach no rows. The application
-- is not affected: it connects as the table's owner, which the policies do not apply to.
alter table payments enable row level security;

-- To check afterwards:
--   select count(*) from payments;                                   -- 0 before the first start
--   select count(*) from expense_splits where is_settled = true;     -- 0 after the first start,
--                                                                    -- unless a trip is waiting for a rate
