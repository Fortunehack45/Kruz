-- v75: Symmetric 1:1 Squads karma weight for silent downvotes (+1 upvote, -1 downvote)

CREATE OR REPLACE FUNCTION public.sync_squad_vote_counts()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $function$
begin
  if tg_op = 'INSERT' then
    if new.vote = 1 then
      update public.posts set upvotes_count = upvotes_count + 1 where id = new.post_id;
      update public.profiles set karma_score = karma_score + 1 where id = (select author_id from public.posts where id = new.post_id);
    else
      update public.posts set downvotes_count = downvotes_count + 1 where id = new.post_id;
      update public.profiles set karma_score = karma_score - 1 where id = (select author_id from public.posts where id = new.post_id);
    end if;
  elsif tg_op = 'UPDATE' and old.vote <> new.vote then
    if new.vote = 1 then
      update public.posts set upvotes_count = upvotes_count + 1, downvotes_count = greatest(0, downvotes_count - 1) where id = new.post_id;
      update public.profiles set karma_score = karma_score + 2 where id = (select author_id from public.posts where id = new.post_id);
    else
      update public.posts set downvotes_count = downvotes_count + 1, upvotes_count = greatest(0, upvotes_count - 1) where id = new.post_id;
      update public.profiles set karma_score = karma_score - 2 where id = (select author_id from public.posts where id = new.post_id);
    end if;
  elsif tg_op = 'DELETE' then
    if old.vote = 1 then
      update public.posts set upvotes_count = greatest(0, upvotes_count - 1) where id = old.post_id;
      update public.profiles set karma_score = karma_score - 1 where id = (select author_id from public.posts where id = old.post_id);
    else
      update public.posts set downvotes_count = greatest(0, downvotes_count - 1) where id = old.post_id;
      update public.profiles set karma_score = karma_score + 1 where id = (select author_id from public.posts where id = old.post_id);
    end if;
  end if;
  return null;
end;
$function$;
