-- JavaKQA 问答域增量 DDL：全部使用 if not exists，可重复执行，不清空已有数据。
-- 当前本机已安装 pg_trgm 与 pgvector（0.8.2），kb_chunk 含 vector(1024) 列。

create extension if not exists pg_trgm;
create extension if not exists vector;

create table if not exists qa_conversation (
    id bigserial primary key,
    conversation_id varchar(64) not null unique,
    user_id varchar(64) not null,
    title varchar(200) not null,
    status varchar(20) not null,
    last_message_at timestamp,
    created_at timestamp not null default current_timestamp,
    updated_at timestamp not null default current_timestamp
);

alter table qa_conversation add column if not exists deleted_at timestamp;

create index if not exists idx_qa_conversation_user_id
    on qa_conversation(user_id, updated_at desc) where deleted_at is null;

create table if not exists qa_message (
    id bigserial primary key,
    message_id varchar(64) not null unique,
    conversation_id varchar(64) not null,
    role varchar(20) not null,
    content text not null,
    status varchar(32) not null,
    model_id varchar(100),
    latency_ms integer,
    created_at timestamp not null default current_timestamp
);

-- 旧 schema 的 status 是 varchar(20)，装不下平台当前使用的 PENDING_IMPLEMENTATION。
alter table qa_message alter column status type varchar(32);

alter table qa_message add column if not exists answer_mode varchar(20);
alter table qa_message add column if not exists gate_score numeric(6,4);
alter table qa_message add column if not exists gate_reason varchar(200);
alter table qa_message add column if not exists decided_by varchar(20);
alter table qa_message add column if not exists input_tokens integer;
alter table qa_message add column if not exists output_tokens integer;
alter table qa_message add column if not exists finish_reason varchar(30);
alter table qa_message add column if not exists follow_up_suggestions text;
alter table qa_message add column if not exists deleted_at timestamp;

create index if not exists idx_qa_message_conversation_id
    on qa_message(conversation_id, created_at asc) where deleted_at is null;

create table if not exists qa_citation (
    id bigserial primary key,
    message_id varchar(64) not null,
    document_id bigint,
    chunk_id bigint,
    document_title varchar(255) not null,
    section_title varchar(255),
    snippet text,
    source_url varchar(500),
    score numeric(8,4)
);

alter table qa_citation add column if not exists citation_index smallint;

create index if not exists idx_qa_citation_message_id on qa_citation(message_id);

create table if not exists qa_gate_log (
    id bigserial primary key,
    conversation_id varchar(64) not null,
    message_id varchar(64),
    question_hash varchar(64) not null,
    recall_count integer not null,
    top_scores jsonb not null,
    gate_score numeric(6,4),
    high_threshold numeric(6,4),
    low_threshold numeric(6,4),
    mode varchar(20) not null,
    decided_by varchar(20) not null,
    created_at timestamp not null default current_timestamp
);

create index if not exists idx_qa_gate_log_created_at on qa_gate_log(created_at desc);
create index if not exists idx_qa_gate_log_mode on qa_gate_log(mode);

create table if not exists kb_document (
    id bigserial primary key,
    doc_key varchar(64) not null unique,
    title varchar(200) not null,
    tech_category varchar(50) not null default 'other',
    source_type varchar(20) not null,
    source_url varchar(500),
    file_name varchar(255),
    file_size bigint,
    storage_path varchar(500),
    content_hash varchar(64),
    chunk_count integer not null default 0,
    status varchar(20) not null default 'PENDING',
    error_message varchar(500),
    uploaded_by varchar(50),
    parsed_at timestamp,
    deleted_at timestamp,
    created_at timestamp not null default current_timestamp,
    updated_at timestamp not null default current_timestamp
);

create unique index if not exists uk_kb_document_hash
    on kb_document(content_hash) where content_hash is not null and deleted_at is null;
create index if not exists idx_kb_document_status
    on kb_document(status, created_at desc) where deleted_at is null;

create table if not exists kb_chunk (
    id bigserial primary key,
    document_id bigint not null,
    chunk_index integer not null,
    section_title varchar(255),
    content text not null,
    char_count integer,
    content_tsv tsvector,
    embedding vector(1024),
    deleted_at timestamp,
    created_at timestamp not null default current_timestamp
);

alter table kb_chunk add column if not exists embedding vector(1024);

create index if not exists idx_kb_chunk_doc
    on kb_chunk(document_id, chunk_index) where deleted_at is null;
create index if not exists idx_kb_chunk_tsv on kb_chunk using gin(content_tsv);

create table if not exists kb_ingest_task (
    id bigserial primary key,
    document_id bigint not null,
    task_type varchar(20) not null,
    status varchar(20) not null,
    operator_id bigint,
    started_at timestamp not null default current_timestamp,
    finished_at timestamp,
    error_message varchar(500)
);

create index if not exists idx_kb_ingest_task_doc on kb_ingest_task(document_id, started_at desc);

create table if not exists qa_feedback (
    id bigserial primary key,
    message_id varchar(64) not null,
    conversation_id varchar(64),
    user_id varchar(64),
    rating smallint,
    feedback_type varchar(20),
    content text,
    status varchar(20) not null default 'PENDING',
    handler_id bigint,
    handled_at timestamp,
    handle_note varchar(500),
    created_at timestamp not null default current_timestamp
);

create index if not exists idx_qa_feedback_status on qa_feedback(status, created_at desc);
create index if not exists idx_qa_feedback_message on qa_feedback(message_id);
