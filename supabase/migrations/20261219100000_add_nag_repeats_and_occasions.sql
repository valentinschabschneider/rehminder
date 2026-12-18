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

-- The date a reminder gets ready for, such as a birthday: its start and deadline come before it.
alter table public.reminders
    add column occasion_name text,
    add column occasion_date date;

alter table public.reminders
    add constraint reminders_occasion_complete_check
        check ((occasion_name is null) = (occasion_date is null)),
    add constraint reminders_occasion_name_length_check
        check (occasion_name is null or char_length(occasion_name) <= 200);
