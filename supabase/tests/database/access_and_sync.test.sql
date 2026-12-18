begin;
create extension if not exists pgtap with schema extensions;
set local search_path = public, extensions;

select plan(66);

select ok(
  (select bool_and(relrowsecurity) from pg_class where relnamespace = 'public'::regnamespace and relkind in ('r', 'p')),
  'every public table has RLS enabled'
);

insert into auth.users (id, email) values
  ('00000000-0000-0000-0000-00000000000a', 'anna@example.com'),
  ('00000000-0000-0000-0000-00000000000b', 'ben@example.com');

-- Anna
set local role authenticated;
set local request.jwt.claims = '{"sub": "00000000-0000-0000-0000-00000000000a", "role": "authenticated"}';

select lives_ok(
  $$insert into places (id, name, latitude, longitude)
    values ('10000000-0000-0000-0000-000000000000', 'Home', 48.12, 14.87)$$,
  'a user can add a place'
);
select lives_ok(
  $$insert into reminders (id, title, place_id, place_trigger, updated_at)
    values ('20000000-0000-0000-0000-000000000000', 'Pack swim bag',
            '10000000-0000-0000-0000-000000000000', 'arrive', now() - interval '1 hour')$$,
  'a user can add a reminder at their own place'
);
select is((select user_id from reminders), '00000000-0000-0000-0000-00000000000a'::uuid, 'the owner is filled in');
select is((select is_saved from places), true, 'places are saved for next time unless marked otherwise');
select lives_ok(
  $$insert into places (id, name, latitude, longitude, google_place_id, address, is_saved, location_fetched_at)
    values ('10000000-0000-0000-0000-000000000001', 'BILLA', 48.12, 14.87, 'ChIJexample',
            'Hauptplatz 1, 3300 Amstetten', false, now())$$,
  'a user can add a one-time place from the search'
);
select throws_ok(
  $$insert into places (id, name, latitude, longitude, google_place_id)
    values (gen_random_uuid(), 'BILLA', 48.12, 14.87, 'ChIJexample')$$,
  '23514', null, 'coordinates from Google need the time they were fetched'
);
select throws_ok(
  $$insert into places (id, name, latitude, longitude, google_place_id, location_fetched_at)
    values (gen_random_uuid(), 'BILLA', 48.12, 14.87, '', now())$$,
  '23514', null, 'a place ID cannot be empty'
);
select throws_ok(
  $$insert into places (id, user_id, name, latitude, longitude)
    values (gen_random_uuid(), '00000000-0000-0000-0000-00000000000b', 'Home', 0, 0)$$,
  '42501', null, 'a user cannot add rows for someone else'
);
select throws_ok(
  $$update reminders set user_id = '00000000-0000-0000-0000-00000000000b', place_id = null, place_trigger = null$$,
  '42501', null, 'a user cannot give a reminder to someone else'
);
select throws_ok($$delete from reminders$$, '42501', null, 'rows are marked as deleted, never removed');
select throws_ok(
  $$insert into reminders (id, title, place_id) values (gen_random_uuid(), 'x', '10000000-0000-0000-0000-000000000000')$$,
  '23514', null, 'a place needs a trigger'
);
select throws_ok(
  $$insert into reminders (id, title, not_before, deadline) values (gen_random_uuid(), 'x', now(), now() - interval '1 hour')$$,
  '23514', null, 'the deadline must be after the start time'
);

-- Sync rules
update reminders set title = 'Newer', updated_at = now() - interval '10 minutes';
select is((select title from reminders), 'Newer', 'a newer change is applied');
update reminders set title = 'Older', updated_at = now() - interval '30 minutes';
select is((select title from reminders), 'Newer', 'an older change that arrives late is ignored');
update reminders set title = 'Wrong clock', updated_at = now() + interval '1 year';
select is((select updated_at from reminders), now(), 'a change from the future is limited to the server time');

-- "Any BILLA" or "any supermarket"
select lives_ok(
  $$insert into reminders (id, title, place_trigger, store_kind, store_query)
    values (gen_random_uuid(), 'Buy milk', 'arrive', 'chain', 'BILLA')$$,
  'a reminder can start at any store of a chain'
);
select throws_ok(
  $$insert into reminders (id, title, place_id, place_trigger, store_kind, store_query)
    values (gen_random_uuid(), 'x', '10000000-0000-0000-0000-000000000000', 'arrive', 'type', 'supermarket')$$,
  '23514', null, 'a reminder has one place or one kind of store, not both'
);
select throws_ok(
  $$insert into reminders (id, title, place_trigger, store_kind, store_query)
    values (gen_random_uuid(), 'x', 'leave', 'chain', 'BILLA')$$,
  '23514', null, 'stores only start a reminder on arrival'
);
select throws_ok(
  $$insert into reminders (id, title, store_kind, store_query) values (gen_random_uuid(), 'x', 'chain', 'BILLA')$$,
  '23514', null, 'a store rule needs a trigger'
);

-- Nagging, repeats and dates
select is((select nag from reminders where title = 'Buy milk'), 'gently', 'reminders nag gently unless set otherwise');
select lives_ok(
  $$insert into reminders (id, title, deadline, nag, repeats, occasion_name, occasion_date)
    values (gen_random_uuid(), 'Buy a present', now() + interval '1 day', 'hard', 'yearly', 'Mum', current_date + 2)$$,
  'a reminder can repeat and get ready for a date'
);
select throws_ok(
  $$insert into reminders (id, title, nag) values (gen_random_uuid(), 'x', 'always')$$,
  '23514', null, 'nagging is off, gently or hard'
);
select throws_ok(
  $$insert into reminders (id, title, repeats) values (gen_random_uuid(), 'x', 'weekly:monday')$$,
  '23514', null, 'repeats follow the stored format'
);
select lives_ok(
  $$insert into reminders (id, title, deadline, repeats, time_zone)
    select gen_random_uuid(), 'Repeats', now() + interval '1 day', repeats, 'Europe/Vienna'
    from unnest(array['daily', 'weekly', 'weekly:MONDAY', 'weekly:TUESDAY,SUNDAY', 'monthly', 'monthly:29',
                      'monthly:31', 'yearly', 'yearly:30']) as repeats$$,
  'every kind of repeat can be stored with its time zone'
);
select throws_ok(
  format('insert into reminders (id, title, deadline, repeats) values (gen_random_uuid(), %L, now(), %L)', 'x', repeats),
  '23514', null, format('"%s" is not a repeat', repeats)
) from unnest(array['weekly:SOMEDAY', 'weekly:', 'weekly:MONDAY,', 'daily:MONDAY', 'monthly:28', 'yearly:32']) as repeats;
select throws_ok(
  $$insert into reminders (id, title, repeats) values (gen_random_uuid(), 'x', 'daily')$$,
  '23514', null, 'a repeat needs a time to count from'
);
select throws_ok(
  $$insert into reminders (id, title, time_zone) values (gen_random_uuid(), 'x', '')$$,
  '23514', null, 'a time zone cannot be empty'
);
select throws_ok(
  $$insert into reminders (id, title, time_zone) values (gen_random_uuid(), 'x', repeat('x', 65))$$,
  '23514', null, 'a time zone has at most 64 characters'
);
select lives_ok(
  $$insert into reminders (id, title, place_id, place_trigger, arrive_by, travel_mode, travel_buffer_min, repeats)
    values (gen_random_uuid(), 'Trip', '10000000-0000-0000-0000-000000000000', 'arrive', now(), 'walk', 5, 'daily')$$,
  'a trip can repeat'
);
select throws_ok(
  format('insert into reminders (id, title, place_id, place_trigger, arrive_by, travel_mode, travel_buffer_min, %I)
    values (gen_random_uuid(), %L, %L, %L, now(), %L, 5, now())',
    other, 'x', '10000000-0000-0000-0000-000000000000', 'arrive', 'walk'),
  '23514', null, format('a trip has no %s of its own', other)
) from unnest(array['deadline', 'not_before']) as other;

-- An app that doesn't know repeats yet leaves the column out of its upload.
insert into reminders (id, title, deadline, repeats, time_zone, updated_at)
  values ('20000000-0000-0000-0000-000000000001', 'Water plants', now(), 'daily', 'Europe/Vienna', now() - interval '1 hour');
insert into reminders (id, title, deadline) values ('20000000-0000-0000-0000-000000000001', 'Water plants', null)
  on conflict (id) do update set title = excluded.title, deadline = excluded.deadline, updated_at = excluded.updated_at;
select results_eq(
  $$select deadline, repeats, time_zone from reminders where id = '20000000-0000-0000-0000-000000000001'$$,
  $$values (null::timestamptz, null::text, null::text)$$,
  'an old app can remove the time of a repeating reminder, which ends the repeat'
);
select throws_ok(
  $$insert into reminders (id, title, occasion_name) values (gen_random_uuid(), 'x', 'Mum')$$,
  '23514', null, 'a date needs both its name and its day'
);

-- Deleted rows keep nothing personal
insert into places (id, name, latitude, longitude, google_place_id, address, location_fetched_at, updated_at)
  values ('10000000-0000-0000-0000-000000000002', 'Doctor', 48.12, 14.87, 'ChIJexample', 'Hauptplatz 1', now(),
          now() - interval '1 hour');
insert into reminders (id, title, notes, occasion_name, occasion_date, updated_at)
  values ('20000000-0000-0000-0000-000000000002', 'Secret', 'Very secret', 'Mum', current_date, now() - interval '1 hour');
update places set deleted_at = now(), updated_at = now() - interval '2 hours'
  where id = '10000000-0000-0000-0000-000000000002';
select is(
  (select name from places where id = '10000000-0000-0000-0000-000000000002'), 'Doctor',
  'a deletion older than the stored change is ignored and blanks nothing'
);
update places set deleted_at = now(), updated_at = now() - interval '30 minutes'
  where id = '10000000-0000-0000-0000-000000000002';
update reminders set deleted_at = now(), updated_at = now() - interval '30 minutes'
  where id = '20000000-0000-0000-0000-000000000002';
select results_eq(
  $$select name, address, google_place_id, location_fetched_at, latitude, longitude
    from places where id = '10000000-0000-0000-0000-000000000002'$$,
  $$values ('-', null::text, null::text, null::timestamptz, 0::float8, 0::float8)$$,
  'a deleted place is blanked'
);
select results_eq(
  $$select title, notes, occasion_name, occasion_date from reminders where id = '20000000-0000-0000-0000-000000000002'$$,
  $$values ('-', '', null::text, null::date)$$,
  'a deleted reminder is blanked'
);
insert into reminders (id, title, notes, deleted_at)
  values ('20000000-0000-0000-0000-000000000003', 'Secret', 'Very secret', now());
select is(
  (select title || notes from reminders where id = '20000000-0000-0000-0000-000000000003'), '-',
  'a reminder that is already deleted when it is first uploaded is blanked too'
);

-- The daily limit of parse-reminder
select is(
  (select count(*) from generate_series(1, 50) where public.count_parse_reminder_call()), 50::bigint,
  '50 calls a day are allowed'
);
select is(public.count_parse_reminder_call(), false, 'the 51st call of the day is not');
select throws_ok(
  $$select * from private.parse_reminder_calls$$, '42501', null, 'users cannot reach the counted calls'
);
select throws_ok($$select private.purge()$$, '42501', null, 'users cannot purge');

-- Ben
set local request.jwt.claims = '{"sub": "00000000-0000-0000-0000-00000000000b", "role": "authenticated"}';

select is_empty($$select 1 from places$$, 'a user cannot see the places of others');
select is_empty($$select 1 from reminders$$, 'a user cannot see the reminders of others');
select is_empty($$update reminders set title = 'Hacked' returning 1$$, 'a user cannot change the reminders of others');
select throws_ok(
  $$insert into reminders (id, title, place_id, place_trigger)
    values (gen_random_uuid(), 'x', '10000000-0000-0000-0000-000000000000', 'arrive')$$,
  '23503', null, 'a user cannot use the place of someone else'
);

select is(public.count_parse_reminder_call(), true, 'the limit of one user does not affect others');
insert into places (id, name, latitude, longitude) values ('10000000-0000-0000-0000-00000000000b', 'Home', 48.12, 14.87);
insert into reminders (id, title) values ('20000000-0000-0000-0000-00000000000b', 'Call Anna');

-- Signed in without a user, which should never happen
set local request.jwt.claims = '{"role": "authenticated"}';
select throws_ok($$select public.delete_account()$$, '42501', 'Sign in first', 'deleting the account needs a user');
select throws_ok(
  $$select public.count_parse_reminder_call()$$, '42501', 'Sign in first', 'counting a call needs a user'
);

-- Signed out
set local role anon;
set local request.jwt.claims = '{"role": "anon"}';
select throws_ok($$select 1 from reminders$$, '42501', null, 'signed-out requests cannot read reminders');
select throws_ok($$select public.delete_account()$$, '42501', null, 'signed-out requests cannot delete accounts');
select throws_ok(
  $$select public.count_parse_reminder_call()$$, '42501', null, 'signed-out requests cannot count calls'
);

reset role;
select is_empty(
  $$select proname from pg_proc where pronamespace = 'public'::regnamespace and has_function_privilege('anon', oid, 'execute')$$,
  'signed-out requests can call no function at all'
);
select ok(
  (select relrowsecurity from pg_class where oid = 'private.parse_reminder_calls'::regclass),
  'the counted calls have RLS enabled'
);

-- Purging. The triggers are off so that rows can look old.
select results_eq(
  $$select schedule, command from cron.job where jobname = 'purge' and active$$,
  $$values ('17 3 * * *', 'select private.purge()')$$,
  'the purge runs every day'
);
alter table places disable trigger user;
alter table reminders disable trigger user;
insert into places (id, user_id, name, latitude, longitude, deleted_at, synced_at)
  select id::uuid, '00000000-0000-0000-0000-00000000000b', '-', 0, 0, now() - age, now() - age
  from (values ('30000000-0000-0000-0000-000000000001', interval '91 days'), -- used by a purged reminder
               ('30000000-0000-0000-0000-000000000002', interval '91 days'), -- used by a reminder that stays
               ('30000000-0000-0000-0000-000000000003', interval '89 days')) as old (id, age);
insert into reminders (id, user_id, title, place_id, place_trigger, completed_at, deleted_at, synced_at)
  select id::uuid, '00000000-0000-0000-0000-00000000000b', '-', place::uuid, 'arrive', completed_at, deleted_at, synced_at
  from (values
    ('40000000-0000-0000-0000-000000000001', '30000000-0000-0000-0000-000000000001',
     null::timestamptz, now() - interval '91 days', now() - interval '91 days'),
    ('40000000-0000-0000-0000-000000000002', '30000000-0000-0000-0000-000000000002',
     now() - interval '1 year', null, now() - interval '1 year'),
    -- Deleted long ago on a phone that only now came online.
    ('40000000-0000-0000-0000-000000000003', '30000000-0000-0000-0000-000000000003',
     null, now() - interval '91 days', now())
  ) as old (id, place, completed_at, deleted_at, synced_at);
alter table places enable trigger user;
alter table reminders enable trigger user;
insert into private.parse_reminder_calls (user_id, day, calls)
  values ('00000000-0000-0000-0000-00000000000b', (now() at time zone 'utc')::date - 1, 50);
select private.purge();
select results_eq(
  $$select id from reminders where id::text like '40000000-%' order by id$$,
  $$values ('40000000-0000-0000-0000-000000000002'::uuid), ('40000000-0000-0000-0000-000000000003'::uuid)$$,
  'reminders deleted over 90 days ago are purged, done ones stay'
);
select results_eq(
  $$select id from places where id::text like '30000000-%' order by id$$,
  $$values ('30000000-0000-0000-0000-000000000002'::uuid), ('30000000-0000-0000-0000-000000000003'::uuid)$$,
  'places deleted over 90 days ago are purged unless a reminder still uses them'
);
select results_eq(
  $$select user_id, calls from private.parse_reminder_calls order by user_id$$,
  $$values ('00000000-0000-0000-0000-00000000000a'::uuid, 50), ('00000000-0000-0000-0000-00000000000b'::uuid, 1)$$,
  'only the counts of earlier days are purged'
);

-- Deleting the account
set local role authenticated;
set local request.jwt.claims = '{"sub": "00000000-0000-0000-0000-00000000000a", "role": "authenticated"}';
select lives_ok($$select public.delete_account()$$, 'a user can delete their account');
reset role;
select is_empty(
  $$select id from auth.users where id = '00000000-0000-0000-0000-00000000000a'
    union all select user_id from reminders where user_id = '00000000-0000-0000-0000-00000000000a'
    union all select user_id from places where user_id = '00000000-0000-0000-0000-00000000000a'
    union all select user_id from private.parse_reminder_calls where user_id = '00000000-0000-0000-0000-00000000000a'$$,
  'deleting an account deletes its data'
);
select results_eq(
  $$select (select count(*) from auth.users where id = '00000000-0000-0000-0000-00000000000b'),
           (select count(*) from places where id = '10000000-0000-0000-0000-00000000000b'),
           (select count(*) from reminders where id = '20000000-0000-0000-0000-00000000000b'),
           (select count(*) from private.parse_reminder_calls)$$,
  $$values (1::bigint, 1::bigint, 1::bigint, 1::bigint)$$,
  'the account and data of others stay'
);

select * from finish();
rollback;
