-- Buzón de sugerencias: la conversación de soporte se discrimina por tipo.
-- SUPPORT = chat de ayuda existente; SUGGESTION = hilo de sugerencias.
-- Una conversación por usuario y tipo (antes: una por usuario).
alter table support_conversations
  add column kind varchar(20) not null default 'SUPPORT';

alter table support_conversations
  drop index uk_support_conversations_user;

alter table support_conversations
  add unique key uk_support_conversations_user_kind (user_id, kind);
