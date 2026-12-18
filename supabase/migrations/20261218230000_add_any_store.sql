-- "Any Billa" or "any supermarket": the reminder starts at whichever matching store the user walks into.
-- Only the rule is stored. Each phone looks up the stores near it, and their coordinates never reach this table.

alter table public.reminders
    add column store_kind text,
    add column store_query text;

alter table public.reminders
    add constraint reminders_store_kind_check
        check (store_kind is null or store_kind in ('chain', 'type')),
    add constraint reminders_store_query_check
        check (store_query is null or char_length(store_query) between 1 and 100),
    add constraint reminders_store_complete_check
        check ((store_kind is null) = (store_query is null)),
    -- One place, or one kind of store, never both. Stores only start a reminder on arrival.
    add constraint reminders_store_or_place_check
        check (store_kind is null or (place_id is null and place_trigger = 'arrive' and arrive_by is null));

-- Was: a trigger exactly when there is a place. A store rule has a trigger too.
alter table public.reminders drop constraint reminders_check;
alter table public.reminders
    add constraint reminders_place_trigger_needed_check
        check ((place_id is null and store_kind is null) = (place_trigger is null));
