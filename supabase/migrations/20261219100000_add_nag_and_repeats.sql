-- How hard a reminder pushes between its start and its deadline, and how it comes back.
-- When it was last shown is worked out on each phone and is not stored here.

alter table public.reminders
    add column nag text not null default 'gently',
    add column repeats text;

alter table public.reminders
    add constraint reminders_nag_check check (nag in ('off', 'gently', 'hard')),
    -- Such as 'daily', 'weekly' or 'weekly:MONDAY,THURSDAY'.
    add constraint reminders_repeats_check
        check (repeats is null or repeats ~ '^(daily|weekly|monthly|yearly)(:[A-Z]+(,[A-Z]+)*)?$');
