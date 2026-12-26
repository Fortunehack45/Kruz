-- Kruz v28 Schema Upgrade: Groups, Communities, Rules, Banners, Invite Codes,
-- non-recursive conversation RLS helpers, and profile username change tracking.

-- Upgrade public.communities first
alter table public.communities
  add column if not exists banner_url text,
  add column if not exists rules jsonb not null default '[]'::jsonb,
  add column if not exists is_private boolean not null default false,
  add column if not exists updated_at timestamptz not null default now();

create index if not exists idx_communities_campus on public.communities(campus);

-- Upgrade public.conversations & public.conversation_members before SQL helpers reference m.role
alter table public.conversations
  add column if not exists description text not null default '',
  add column if not exists rules jsonb not null default '[]'::jsonb,
  add column if not exists avatar_url text,
  add column if not exists banner_url text,
  add column if not exists accent_color text not null default '#FF4F04',
  add column if not exists invite_code text,
  add column if not exists is_public boolean not null default true,
  add column if not exists members_count integer not null default 1;

alter table public.conversation_members
  add column if not exists role text not null default 'member';

create unique index if not exists idx_conversations_invite_code
  on public.conversations(upper(invite_code)) where invite_code is not null;
create index if not exists idx_conversations_public_groups
  on public.conversations(kind, is_public) where kind = 'group';
create index if not exists idx_conversations_created_by
  on public.conversations(created_by);

create schema if not exists private;
revoke all on schema private from public, anon, authenticated;
grant usage on schema private to authenticated;

create or replace function private.is_conversation_member(p_conv_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
  select exists (
    select 1
    from public.conversation_members m
    where m.conversation_id = p_conv_id
      and m.user_id = (select auth.uid())
  );
$$;

create or replace function private.is_conversation_admin(p_conv_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
  select exists (
    select 1
    from public.conversation_members m
    where m.conversation_id = p_conv_id
      and m.user_id = (select auth.uid())
      and m.role = 'admin'
  );
$$;

revoke all on function private.is_conversation_member(uuid) from public, anon;
grant execute on function private.is_conversation_member(uuid) to authenticated;
revoke all on function private.is_conversation_admin(uuid) from public, anon;
grant execute on function private.is_conversation_admin(uuid) to authenticated;

drop policy if exists "communities_read" on public.communities;
create policy "communities_read" on public.communities
  for select to anon, authenticated using (true);

drop policy if exists "communities_insert" on public.communities;
create policy "communities_insert" on public.communities
  for insert to authenticated with check ((select auth.uid()) = creator_id);

drop policy if exists "communities_update_owner" on public.communities;
create policy "communities_update_owner" on public.communities
  for update to authenticated
  using ((select auth.uid()) = creator_id)
  with check ((select auth.uid()) = creator_id);

drop policy if exists "communities_delete_owner" on public.communities;
create policy "communities_delete_owner" on public.communities
  for delete to authenticated using ((select auth.uid()) = creator_id);

-- Fix recursive RLS on conversation_members and conversations
drop policy if exists "conv_members_read_own" on public.conversation_members;
create policy "conv_members_read_own" on public.conversation_members
  for select to authenticated
  using (user_id = (select auth.uid()) or private.is_conversation_member(conversation_id));

drop policy if exists "conv_members_delete_self" on public.conversation_members;
create policy "conv_members_delete_self" on public.conversation_members
  for delete to authenticated
  using (user_id = (select auth.uid()));

drop policy if exists "conv_read_member" on public.conversations;
create policy "conv_read_member" on public.conversations
  for select to authenticated
  using (
    kind = 'channel'
    or (kind = 'group' and is_public = true)
    or private.is_conversation_member(id)
  );

drop policy if exists "conv_update_admin" on public.conversations;
create policy "conv_update_admin" on public.conversations
  for update to authenticated
  using (created_by = (select auth.uid()) or private.is_conversation_admin(id))
  with check (created_by = (select auth.uid()) or private.is_conversation_admin(id));

-- Profile username change tracking trigger
create or replace function private.handle_profile_update()
returns trigger
language plpgsql
security invoker
set search_path = ''
as $$
begin
  new.updated_at := now();
  if new.handle is distinct from old.handle then
    new.handle := lower(btrim(new.handle));
    if new.handle !~ '^[a-z0-9_]{3,24}$' then
      raise exception 'Username must be 3 to 24 lowercase letters, numbers, or underscores';
    end if;
    new.username_changes_count := coalesce(old.username_changes_count, 0) + 1;
  end if;
  return new;
end;
$$;

revoke all on function private.handle_profile_update() from public, anon, authenticated;

drop trigger if exists trg_profiles_before_update on public.profiles;
create trigger trg_profiles_before_update
  before update on public.profiles
  for each row execute function private.handle_profile_update();

-- Atomic RPCs: create_community, update_community, join_community, leave_community
create or replace function public.create_community(
  p_slug text,
  p_name text,
  p_description text default '',
  p_campus text default 'ALL',
  p_accent_color text default '#FF4F04',
  p_icon_url text default null,
  p_banner_url text default null,
  p_rules jsonb default '[]'::jsonb,
  p_is_private boolean default false
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := (select auth.uid());
  v_clean text;
  v_full_slug text;
  v_row public.communities%rowtype;
begin
  if v_uid is null then raise exception 'Authentication required'; end if;
  v_clean := regexp_replace(lower(btrim(coalesce(p_slug, ''))), '^k/', '');
  v_clean := regexp_replace(v_clean, '[^a-z0-9_-]', '', 'g');
  if char_length(v_clean) < 3 or char_length(v_clean) > 24 then
    raise exception 'Community handle must be 3 to 24 characters';
  end if;
  v_full_slug := 'k/' || v_clean;
  if exists (select 1 from public.communities where lower(slug) = v_full_slug) then
    raise exception 'Community % already exists', v_full_slug;
  end if;

  insert into public.communities (
    slug, name, description, campus, accent_color, icon_url, banner_url, rules, is_private, creator_id, members_count, updated_at
  ) values (
    v_full_slug,
    left(btrim(coalesce(p_name, v_clean)), 36),
    left(coalesce(p_description, ''), 300),
    coalesce(nullif(btrim(p_campus), ''), 'ALL'),
    coalesce(nullif(btrim(p_accent_color), ''), '#FF4F04'),
    p_icon_url,
    p_banner_url,
    coalesce(p_rules, '[]'::jsonb),
    coalesce(p_is_private, false),
    v_uid,
    1,
    now()
  ) returning * into v_row;

  insert into public.community_members (community_slug, user_id, role)
  values (v_row.slug, v_uid, 'admin')
  on conflict (community_slug, user_id) do update set role = 'admin';

  return to_jsonb(v_row) || jsonb_build_object('joined', true, 'is_admin', true);
end;
$$;

create or replace function public.update_community(
  p_slug text,
  p_name text,
  p_description text,
  p_icon_url text default null,
  p_banner_url text default null,
  p_rules jsonb default null,
  p_is_private boolean default null
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := (select auth.uid());
  v_row public.communities%rowtype;
  v_is_admin boolean;
begin
  if v_uid is null then raise exception 'Authentication required'; end if;
  select * into v_row from public.communities where slug = p_slug;
  if not found then raise exception 'Community not found'; end if;
  v_is_admin := (v_row.creator_id = v_uid) or exists (
    select 1 from public.community_members where community_slug = p_slug and user_id = v_uid and role = 'admin'
  );
  if not v_is_admin then raise exception 'Only community admins can edit this community'; end if;

  update public.communities set
    name = coalesce(nullif(left(btrim(p_name), 36), ''), name),
    description = coalesce(left(p_description, 300), description),
    icon_url = coalesce(p_icon_url, icon_url),
    banner_url = coalesce(p_banner_url, banner_url),
    rules = coalesce(p_rules, rules),
    is_private = coalesce(p_is_private, is_private),
    updated_at = now()
  where slug = p_slug
  returning * into v_row;

  return to_jsonb(v_row) || jsonb_build_object('joined', true, 'is_admin', true);
end;
$$;

create or replace function public.join_community(p_slug text)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := (select auth.uid());
  v_count integer;
begin
  if v_uid is null then raise exception 'Authentication required'; end if;
  if not exists (select 1 from public.communities where slug = p_slug) then raise exception 'Community not found'; end if;
  insert into public.community_members (community_slug, user_id, role)
  values (p_slug, v_uid, 'member')
  on conflict (community_slug, user_id) do nothing;
  select count(*)::integer into v_count from public.community_members where community_slug = p_slug;
  update public.communities set members_count = v_count, updated_at = now() where slug = p_slug;
  return jsonb_build_object('ok', true, 'slug', p_slug, 'members_count', v_count, 'joined', true);
end;
$$;

create or replace function public.leave_community(p_slug text)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := (select auth.uid());
  v_count integer;
begin
  if v_uid is null then raise exception 'Authentication required'; end if;
  delete from public.community_members where community_slug = p_slug and user_id = v_uid;
  select count(*)::integer into v_count from public.community_members where community_slug = p_slug;
  update public.communities set members_count = v_count, updated_at = now() where slug = p_slug;
  return jsonb_build_object('ok', true, 'slug', p_slug, 'members_count', v_count, 'joined', false);
end;
$$;

-- Atomic RPCs: create_group_chat, join_group_chat, leave_group_chat, update_group_chat
create or replace function public.create_group_chat(
  p_title text,
  p_description text default '',
  p_rules jsonb default '[]'::jsonb,
  p_avatar_url text default null,
  p_banner_url text default null,
  p_accent_color text default '#FF4F04',
  p_is_public boolean default true
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := (select auth.uid());
  v_code text;
  v_row public.conversations%rowtype;
  v_alphabet text := 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
  v_bytes bytea;
  v_i integer;
begin
  if v_uid is null then raise exception 'Authentication required'; end if;
  if char_length(btrim(coalesce(p_title, ''))) < 2 then raise exception 'Group name must be at least 2 characters'; end if;

  loop
    v_bytes := extensions.gen_random_bytes(4);
    v_code := 'KRZ-';
    for v_i in 0..3 loop
      v_code := v_code || substr(v_alphabet, (get_byte(v_bytes, v_i) % length(v_alphabet)) + 1, 1);
    end loop;
    exit when not exists (select 1 from public.conversations where upper(invite_code) = v_code);
  end loop;

  insert into public.conversations (
    kind, title, topic, description, rules, avatar_url, banner_url, accent_color, invite_code, is_public, members_count, created_by, updated_at
  ) values (
    'group',
    left(btrim(p_title), 40),
    left(coalesce(p_description, ''), 120),
    left(coalesce(p_description, ''), 240),
    coalesce(p_rules, '[]'::jsonb),
    p_avatar_url,
    p_banner_url,
    coalesce(nullif(btrim(p_accent_color), ''), '#FF4F04'),
    v_code,
    coalesce(p_is_public, true),
    1,
    v_uid,
    now()
  ) returning * into v_row;

  insert into public.conversation_members (conversation_id, user_id, role, unread_count)
  values (v_row.id, v_uid, 'admin', 0);

  insert into public.messages (conversation_id, sender_id, body, status)
  values (v_row.id, v_uid, 'Created group ' || v_row.title || '.', 'seen');

  return to_jsonb(v_row) || jsonb_build_object('is_admin', true);
end;
$$;

create or replace function public.join_group_chat(
  p_conversation_id uuid default null,
  p_invite_code text default null
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := (select auth.uid());
  v_row public.conversations%rowtype;
  v_inserted boolean := false;
  v_count integer;
begin
  if v_uid is null then raise exception 'Authentication required'; end if;

  if nullif(btrim(coalesce(p_invite_code, '')), '') is not null then
    select * into v_row from public.conversations
    where kind = 'group' and upper(invite_code) = upper(btrim(p_invite_code));
    if not found then raise exception 'Invalid group invite code'; end if;
  elsif p_conversation_id is not null then
    select * into v_row from public.conversations
    where id = p_conversation_id and kind = 'group' and is_public = true;
    if not found then raise exception 'Group not found or invite required'; end if;
  else
    raise exception 'Provide a group ID or invite code';
  end if;

  insert into public.conversation_members (conversation_id, user_id, role, unread_count)
  values (v_row.id, v_uid, 'member', 0)
  on conflict (conversation_id, user_id) do nothing
  returning true into v_inserted;

  select count(*)::integer into v_count from public.conversation_members where conversation_id = v_row.id;
  update public.conversations set members_count = v_count, updated_at = now() where id = v_row.id
  returning * into v_row;

  if coalesce(v_inserted, false) then
    insert into public.messages (conversation_id, sender_id, body, status)
    values (v_row.id, v_uid, 'Joined the group.', 'seen');
  end if;

  return to_jsonb(v_row) || jsonb_build_object(
    'is_admin', (v_row.created_by = v_uid) or exists (
      select 1 from public.conversation_members where conversation_id = v_row.id and user_id = v_uid and role = 'admin'
    )
  );
end;
$$;

create or replace function public.leave_group_chat(p_conversation_id uuid)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := (select auth.uid());
  v_count integer;
  v_next_admin uuid;
begin
  if v_uid is null then raise exception 'Authentication required'; end if;
  delete from public.conversation_members where conversation_id = p_conversation_id and user_id = v_uid;
  select count(*)::integer into v_count from public.conversation_members where conversation_id = p_conversation_id;

  if v_count > 0 and not exists (
    select 1 from public.conversation_members where conversation_id = p_conversation_id and role = 'admin'
  ) then
    select user_id into v_next_admin from public.conversation_members
    where conversation_id = p_conversation_id order by joined_at asc limit 1;
    if v_next_admin is not null then
      update public.conversation_members set role = 'admin'
      where conversation_id = p_conversation_id and user_id = v_next_admin;
    end if;
  end if;

  update public.conversations set members_count = v_count, updated_at = now() where id = p_conversation_id;
  return jsonb_build_object('ok', true, 'conversation_id', p_conversation_id, 'members_count', v_count);
end;
$$;

create or replace function public.update_group_chat(
  p_conversation_id uuid,
  p_title text,
  p_description text,
  p_rules jsonb default null,
  p_avatar_url text default null,
  p_banner_url text default null,
  p_is_public boolean default null
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := (select auth.uid());
  v_row public.conversations%rowtype;
  v_is_admin boolean;
begin
  if v_uid is null then raise exception 'Authentication required'; end if;
  select * into v_row from public.conversations where id = p_conversation_id and kind = 'group';
  if not found then raise exception 'Group chat not found'; end if;
  v_is_admin := (v_row.created_by = v_uid) or exists (
    select 1 from public.conversation_members where conversation_id = p_conversation_id and user_id = v_uid and role = 'admin'
  );
  if not v_is_admin then raise exception 'Only group admins can edit this group'; end if;

  update public.conversations set
    title = coalesce(nullif(left(btrim(p_title), 40), ''), title),
    topic = coalesce(left(p_description, 120), topic),
    description = coalesce(left(p_description, 240), description),
    rules = coalesce(p_rules, rules),
    avatar_url = coalesce(p_avatar_url, avatar_url),
    banner_url = coalesce(p_banner_url, banner_url),
    is_public = coalesce(p_is_public, is_public),
    updated_at = now()
  where id = p_conversation_id
  returning * into v_row;

  return to_jsonb(v_row) || jsonb_build_object('is_admin', true);
end;
$$;

revoke all on function public.create_community(text, text, text, text, text, text, text, jsonb, boolean) from public, anon;
grant execute on function public.create_community(text, text, text, text, text, text, text, jsonb, boolean) to authenticated;

revoke all on function public.update_community(text, text, text, text, text, jsonb, boolean) from public, anon;
grant execute on function public.update_community(text, text, text, text, text, jsonb, boolean) to authenticated;

revoke all on function public.join_community(text) from public, anon;
grant execute on function public.join_community(text) to authenticated;

revoke all on function public.leave_community(text) from public, anon;
grant execute on function public.leave_community(text) to authenticated;

revoke all on function public.create_group_chat(text, text, jsonb, text, text, text, boolean) from public, anon;
grant execute on function public.create_group_chat(text, text, jsonb, text, text, text, boolean) to authenticated;

revoke all on function public.join_group_chat(uuid, text) from public, anon;
grant execute on function public.join_group_chat(uuid, text) to authenticated;

revoke all on function public.leave_group_chat(uuid) from public, anon;
grant execute on function public.leave_group_chat(uuid) to authenticated;

revoke all on function public.update_group_chat(uuid, text, text, jsonb, text, text, boolean) from public, anon;
grant execute on function public.update_group_chat(uuid, text, text, jsonb, text, text, boolean) to authenticated;

select pg_notify('pgrst', 'reload schema');
