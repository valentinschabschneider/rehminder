-- How hard a reminder pushes between its start and its deadline. When it was last shown is worked out
-- on each phone and is not stored here.

alter table public.reminders
    add column nag text not null default 'gently';

alter table public.reminders
    add constraint reminders_nag_check check (nag in ('off', 'gently', 'hard'));
