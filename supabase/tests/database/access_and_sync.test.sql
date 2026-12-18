begin;
create extension if not exists pgtap with schema extensions;
set local search_path = public, extensions;

select plan(31);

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
select throws_ok(
  $$insert into reminders (id, title, occasion_name) values (gen_random_uuid(), 'x', 'Mum')$$,
  '23514', null, 'a date needs both its name and its day'
);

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

-- Signed out
set local role anon;
set local request.jwt.claims = '{"role": "anon"}';
select throws_ok($$select 1 from reminders$$, '42501', null, 'signed-out requests cannot read reminders');

-- Deleting the account
reset role;
delete from auth.users where id = '00000000-0000-0000-0000-00000000000a';
select is_empty($$select 1 from reminders union all select 1 from places$$, 'deleting an account deletes its data');

select * from finish();
rollback;
