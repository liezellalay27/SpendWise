create or replace function public.reset_current_cycle(p_cycle_id uuid)
returns void
language plpgsql
security invoker
set search_path = public, auth
as $$
declare
    request_user_id uuid := auth.uid();
begin
    if request_user_id is null then
        raise exception 'Authentication is required';
    end if;

    if not exists (
        select 1
        from public.budget_cycles
        where id = p_cycle_id
          and user_id = request_user_id
          and status = 'ACTIVE'
    ) then
        raise exception 'Active budget cycle was not found';
    end if;

    delete from public.expenses
    where user_id = request_user_id
      and cycle_id = p_cycle_id;

    delete from public.income_transactions
    where user_id = request_user_id
      and cycle_id = p_cycle_id;

    delete from public.extra_budgets
    where user_id = request_user_id
      and cycle_id = p_cycle_id;
end;
$$;

revoke all on function public.reset_current_cycle(uuid) from public;
grant execute on function public.reset_current_cycle(uuid) to authenticated;
