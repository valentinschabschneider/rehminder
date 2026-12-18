-- Time zones for repeats, stricter checks, blanking and purging of deleted rows, deleting the account,
-- and a daily limit for parse-reminder.

-- For what must not be reachable through the API, which only exposes the public schema.
create schema private;
revoke all on schema private from public;

alter table public.reminders
    add column time_zone text,
    add constraint reminders_time_zone_check check (char_length(time_zone) between 1 and 64);

comment on column public.reminders.time_zone is
    'Where a repeating reminder''s clock times count, such as Europe/Vienna.';

-- Such as 'daily', 'weekly:MONDAY,THURSDAY' or 'monthly:31'. The day is kept for months that are too short for it.
alter table public.reminders
    drop constraint reminders_repeats_check,
    add constraint reminders_repeats_check check (
        repeats ~ ('^(daily'
            || '|weekly(:(MONDAY|TUESDAY|WEDNESDAY|THURSDAY|FRIDAY|SATURDAY|SUNDAY)'
            || '(,(MONDAY|TUESDAY|WEDNESDAY|THURSDAY|FRIDAY|SATURDAY|SUNDAY))*)?'
            || '|(monthly|yearly)(:(29|30|31))?)$')
    ),
    -- The next times are counted from one of these.
    add constraint reminders_repeats_needs_time_check
        check (repeats is null or num_nonnulls(deadline, arrive_by, not_before) > 0),
    -- Each phone works out a trip's start and leave time from arrive_by.
    add constraint reminders_trip_times_check
        check (arrive_by is null or (deadline is null and not_before is null));

-- Deleted rows stay for a while so that other devices learn about the deletion, but without their content.
-- Triggers run in the order of their names: these come after apply_sync_rules, and not at all for a change it ignores.
create function private.tidy_reminder()
returns trigger
language plpgsql
security invoker
set search_path = ''
as $$
begin
    if new.deleted_at is not null then
        new.title := '-';
        new.notes := '';
        new.occasion_name := null;
        new.occasion_date := null;
    end if;

    -- App versions that don't know repeats leave the column out, so it stays when they remove the last time.
    if tg_op = 'UPDATE' and new.repeats = old.repeats
        and num_nonnulls(new.deadline, new.arrive_by, new.not_before) = 0 then
        new.repeats := null;
        new.time_zone := null;
    end if;
    return new;
end;
$$;

create function private.tidy_place()
returns trigger
language plpgsql
security invoker
set search_path = ''
as $$
begin
    if new.deleted_at is not null then
        new.name := '-';
        new.address := null;
        new.google_place_id := null;
        new.location_fetched_at := null;
        new.latitude := 0;
        new.longitude := 0;
    end if;
    return new;
end;
$$;

revoke execute on function private.tidy_reminder(), private.tidy_place() from public;

create trigger tidy_reminder before insert or update on public.reminders
    for each row execute function private.tidy_reminder();
create trigger tidy_place before insert or update on public.places
    for each row execute function private.tidy_place();

-- Rows that were deleted before: the triggers blank them.
update public.reminders set deleted_at = deleted_at where deleted_at is not null;
update public.places set deleted_at = deleted_at where deleted_at is not null;

-- How often each user called parse-reminder on a day (UTC). Every call costs money.
create table private.parse_reminder_calls (
    user_id uuid not null references auth.users (id) on delete cascade,
    day date not null,
    calls integer not null,
    primary key (user_id, day)
);
alter table private.parse_reminder_calls enable row level security;
revoke all on private.parse_reminder_calls from public, anon, authenticated;

create function public.count_parse_reminder_call()
returns boolean
language plpgsql
security definer
set search_path = ''
as $$
begin
    if auth.uid() is null then
        raise exception 'Sign in first' using errcode = '42501';
    end if;

    -- One statement, so that calls at the same time can't get past the limit.
    insert into private.parse_reminder_calls as today (user_id, day, calls)
    values (auth.uid(), (now() at time zone 'utc')::date, 1)
    on conflict (user_id, day) do update set calls = today.calls + 1 where today.calls < 50;
    return found;
end;
$$;

comment on function public.count_parse_reminder_call() is
    'Counts one parse-reminder call of the signed-in user. False once the 50 calls of the day are used up.';

create function public.delete_account()
returns void
language plpgsql
security definer
set search_path = ''
as $$
begin
    if auth.uid() is null then
        raise exception 'Sign in first' using errcode = '42501';
    end if;
    delete from auth.users where id = auth.uid();
end;
$$;

comment on function public.delete_account() is 'Deletes the signed-in user. Their places and reminders go with them.';

revoke execute on function public.count_parse_reminder_call(), public.delete_account()
    from public, anon, authenticated, service_role;
grant execute on function public.count_parse_reminder_call(), public.delete_account() to authenticated;

create function private.purge()
returns void
language plpgsql
security invoker
set search_path = ''
as $$
begin
    -- synced_at is when the deletion reached the server. deleted_at comes from the device, which may have a wrong
    -- clock or may have been offline for months, and other devices still need time to learn about it.
    delete from public.reminders
    where deleted_at is not null and synced_at < now() - interval '90 days';

    delete from public.places
    where deleted_at is not null and synced_at < now() - interval '90 days'
        and not exists (select from public.reminders where reminders.place_id = places.id);

    delete from private.parse_reminder_calls where day < (now() at time zone 'utc')::date;
end;
$$;

revoke execute on function private.purge() from public;

create extension if not exists pg_cron with schema pg_catalog;
select cron.schedule('purge', '17 3 * * *', 'select private.purge()');

-- Supabase's own event trigger function on the hosted project. Nobody needs to call it, and event triggers don't
-- need this permission. It doesn't exist locally.
do $$
begin
    if to_regprocedure('public.rls_auto_enable()') is not null then
        revoke execute on function public.rls_auto_enable() from public, anon, authenticated;
    end if;
end;
$$;
