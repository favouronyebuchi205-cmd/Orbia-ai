-- Keep the signup trigger's default response style compatible with its check constraint.
alter table public.user_preferences
  alter column response_style set default 'friendly';

alter table public.user_preferences
  drop constraint if exists user_preferences_response_style_check;

alter table public.user_preferences
  add constraint user_preferences_response_style_check
  check (response_style = any (array['friendly','professional','simple','detailed','clear']::text[]));

-- Profile details collected during first-run onboarding.
alter table public.profiles
  add column if not exists nickname text not null default '',
  add column if not exists nationality text not null default '',
  add column if not exists interests text[] not null default '{}',
  add column if not exists bio text not null default '';
