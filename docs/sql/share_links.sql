-- Plan Pin: share links (ADR-011 in docs/software-design-document.md)
--
-- Run this in Supabase (SQL editor) BEFORE deploying the release that contains the ShareLink
-- entity. Production runs with ddl-auto: validate — without this table the application does
-- not start. It only adds; the release before does not notice it. Safe to run twice.
--
-- The table and its two unique constraints are what Hibernate generates from
-- com.wego.entity.ShareLink for PostgreSQL. The last statement is for Supabase, not for
-- Hibernate.
--
-- Done on the production database on 2026-12-08 (migration create_share_links_table).

create table if not exists share_links (
    id uuid not null,
    created_at timestamp(6) with time zone not null,
    created_by uuid not null,
    token varchar(64) not null,
    trip_id uuid not null,
    primary key (id),
    constraint uk_share_link_trip unique (trip_id),
    constraint uk_share_link_token unique (token)
);

-- Supabase gives its Data API roles (anon, authenticated) every right on a new table in
-- public. With row level security on and no policies, they reach no rows — and a row here is
-- the key to a trip. The application is not affected: it connects as the table's owner,
-- which the policies do not apply to.
alter table share_links enable row level security;

-- To check afterwards:
--   select count(*) from share_links;      -- 0 until someone shares a trip
--
-- To stop every share at once (each link stops working with the next request):
--   delete from share_links;
