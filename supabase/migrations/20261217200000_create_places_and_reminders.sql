-- Synced copies of the places and reminders on a user's devices.
-- Only people who sign in have rows here. Without an account, everything stays on the phone.

create table public.places (
  id uuid primary key,
  user_id uuid not null default auth.uid() references auth.users (id) on delete cascade,
  name text not null check (char_length(name) between 1 and 100),
  latitude double precision not null check (latitude between -90 and 90),
  longitude double precision not null check (longitude between -180 and 180),
  radius_m integer not null default 150 check (radius_m between 100 and 5000),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  deleted_at timestamptz,
  synced_at timestamptz not null default now(),
  -- Lets reminders reference a place together with its owner.
  unique (id, user_id)
);

create table public.reminders (
  id uuid primary key,
  user_id uuid not null default auth.uid() references auth.users (id) on delete cascade,
  title text not null check (char_length(title) between 1 and 200),
  notes text not null default '' check (char_length(notes) <= 5000),
  not_before timestamptz,
  place_id uuid,
  place_trigger text check (place_trigger in ('arrive', 'leave')),
  deadline timestamptz,
  deadline_action text not null default 'ring' check (deadline_action in ('ring', 'notify')),
  completed_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  deleted_at timestamptz,
  synced_at timestamptz not null default now(),
  -- A reminder can only use a place that belongs to the same user.
  foreign key (place_id, user_id) references public.places (id, user_id),
  check ((place_id is null) = (place_trigger is null)),
  check (deadline > not_before)
);

comment on column public.places.updated_at is 'When the user made the change on their device. The latest change wins.';
comment on column public.places.deleted_at is 'Set instead of deleting the row, so other devices learn about the deletion.';
comment on column public.places.synced_at is 'Set by the server on every write. Devices download rows newer than their last sync.';
comment on column public.reminders.updated_at is 'When the user made the change on their device. The latest change wins.';
comment on column public.reminders.deleted_at is 'Set instead of deleting the row, so other devices learn about the deletion.';
comment on column public.reminders.synced_at is 'Set by the server on every write. Devices download rows newer than their last sync.';

-- Support the RLS policies, the download of changes and the foreign key.
create index places_user_id_synced_at_idx on public.places (user_id, synced_at);
create index reminders_user_id_synced_at_idx on public.reminders (user_id, synced_at);
create index reminders_place_id_user_id_idx on public.reminders (place_id, user_id);

create function public.apply_sync_rules()
returns trigger
language plpgsql
security invoker
set search_path = ''
as $$
begin
  -- A device with a wrong clock must not block later changes from other devices.
  new.updated_at := least(new.updated_at, now());

  if tg_op = 'UPDATE' and new.updated_at < old.updated_at then
    return null; -- An older change arrived late. Keep the newer one.
  end if;

  new.synced_at := clock_timestamp();
  return new;
end;
$$;

revoke execute on function public.apply_sync_rules() from public, anon, authenticated;

create trigger apply_sync_rules before insert or update on public.places
  for each row execute function public.apply_sync_rules();
create trigger apply_sync_rules before insert or update on public.reminders
  for each row execute function public.apply_sync_rules();

-- Signed-in users reach only their own rows. Signed-out requests reach nothing.
alter table public.places enable row level security;
alter table public.reminders enable row level security;

revoke all on public.places, public.reminders from public, anon, authenticated;
grant select, insert, update on public.places, public.reminders to authenticated;
grant select, insert, update, delete on public.places, public.reminders to service_role;

create policy "Users read their own places" on public.places
  for select to authenticated using ((select auth.uid()) = user_id);
create policy "Users add their own places" on public.places
  for insert to authenticated with check ((select auth.uid()) = user_id);
create policy "Users change their own places" on public.places
  for update to authenticated
  using ((select auth.uid()) = user_id) with check ((select auth.uid()) = user_id);

create policy "Users read their own reminders" on public.reminders
  for select to authenticated using ((select auth.uid()) = user_id);
create policy "Users add their own reminders" on public.reminders
  for insert to authenticated with check ((select auth.uid()) = user_id);
create policy "Users change their own reminders" on public.reminders
  for update to authenticated
  using ((select auth.uid()) = user_id) with check ((select auth.uid()) = user_id);
