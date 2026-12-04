-- Chat de soporte entre los usuarios y el equipo de Galibu.
-- Una conversación por usuario; los mensajes se guardan por separado para
-- poder paginar y marcar no leídos de cada lado.
create table if not exists support_conversations (
  id varchar(64) not null primary key,
  user_id varchar(64) not null,
  user_name varchar(120) not null default '',
  user_email varchar(160) not null default '',
  user_role varchar(20) not null default '',
  status varchar(20) not null default 'OPEN',
  last_message varchar(255) not null default '',
  last_message_at bigint not null default 0,
  unread_for_monitor int not null default 0,
  unread_for_user int not null default 0,
  created_at bigint not null,
  updated_at bigint not null,
  unique key uk_support_conversations_user (user_id),
  key idx_support_conversations_last (last_message_at)
);

create table if not exists support_messages (
  id varchar(64) not null primary key,
  conversation_id varchar(64) not null,
  sender_type varchar(10) not null,
  sender_name varchar(120) not null default '',
  text text not null,
  created_at bigint not null,
  key idx_support_messages_conversation (conversation_id, created_at)
);
