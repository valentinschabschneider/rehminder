-- Places from Google's search, and places that only one reminder uses.

alter table public.places
  add column google_place_id text check (char_length(google_place_id) between 1 and 300),
  add column address text check (char_length(address) <= 500),
  add column is_saved boolean not null default true,
  add column location_fetched_at timestamptz,
  -- Google allows keeping its coordinates for 30 days, so devices need to know when to fetch them again.
  add constraint places_google_location_fetched_check
    check (google_place_id is null or location_fetched_at is not null);

comment on column public.places.google_place_id is 'Google allows keeping the place ID forever, but its coordinates only for 30 days.';
comment on column public.places.is_saved is 'False for a place that only one reminder uses. It is not offered for other reminders.';
comment on column public.places.location_fetched_at is 'When the coordinates came from Google. Devices fetch them again after about 25 days.';
