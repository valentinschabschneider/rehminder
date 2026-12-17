-- "Be there by" reminders: arrive at the reminder's place by arrive_by, travelling by travel_mode.
-- The leave time itself is worked out on each phone and is not stored here.

alter table public.reminders
    add column arrive_by timestamptz,
    add column travel_mode text,
    add column travel_buffer_min integer;

alter table public.reminders
    add constraint reminders_travel_mode_check
        check (travel_mode is null or travel_mode in ('drive', 'transit', 'bicycle', 'walk')),
    add constraint reminders_travel_buffer_check
        check (travel_buffer_min is null or travel_buffer_min between 0 and 120),
    -- A trip needs all three fields and a place to go to.
    add constraint reminders_trip_complete_check
        check (
            (arrive_by is null and travel_mode is null and travel_buffer_min is null)
            or (arrive_by is not null and travel_mode is not null and travel_buffer_min is not null
                and place_id is not null)
        );
