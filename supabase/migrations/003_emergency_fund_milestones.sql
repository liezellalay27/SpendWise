alter table public.budget_cycles
    add column if not exists emergency_fund_milestones_cents bigint[]
    not null default array[1000000, 2000000]::bigint[];

alter table public.budget_cycles
    drop constraint if exists budget_cycles_emergency_fund_milestones_check;

alter table public.budget_cycles
    add constraint budget_cycles_emergency_fund_milestones_check
    check (
        cardinality(emergency_fund_milestones_cents) between 1 and 10
        and 0 < all (emergency_fund_milestones_cents)
    );
