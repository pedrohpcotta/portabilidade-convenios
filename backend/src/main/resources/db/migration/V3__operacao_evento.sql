-- V3__operacao_evento.sql — copiado literalmente de specs/03-domain-model.md §Schema (Flyway)
create table operacao_evento (
  id bigserial primary key,
  operacao_id uuid not null references operacao(id),
  tipo varchar(40) not null,
  status_anterior varchar(20),
  status_novo varchar(20),
  origem varchar(10) not null,
  detalhe jsonb not null default '{}'::jsonb,
  ocorrido_em timestamptz not null
);
create index ix_evento_operacao on operacao_evento (operacao_id, id);

create or replace function bloquear_alteracao_evento() returns trigger as $$
begin
  raise exception 'operacao_evento é append-only: % não permitido', tg_op;
end; $$ language plpgsql;

create trigger trg_evento_append_only
  before update or delete on operacao_evento
  for each row execute function bloquear_alteracao_evento();
