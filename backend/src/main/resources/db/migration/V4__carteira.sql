-- V4__carteira.sql — copiado literalmente de specs/03-domain-model.md §Schema (Flyway)
create table carteira_recebivel (
  id uuid primary key,
  parcela_id varchar(64) not null unique,
  operacao_id uuid not null references operacao(id),
  beneficiario_id varchar(64) not null,
  convenio_id varchar(64) not null,
  valor numeric(15,2) not null,
  data_desconto date not null,
  conta_banco char(3) not null,
  conta_agencia char(4) not null,
  conta_numero varchar(16) not null,
  incluida_em timestamptz not null
);
